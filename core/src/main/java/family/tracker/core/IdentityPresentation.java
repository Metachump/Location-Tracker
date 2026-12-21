package family.tracker.core;

import java.nio.charset.StandardCharsets;
import java.security.AlgorithmParameters;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.Signature;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.ECParameterSpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Arrays;
import java.util.Base64;
import java.util.regex.Pattern;

/**
 * Offline client wire contract for one explicit initial enrollment or renewal.
 * No provider SDK, network, credential storage, location, key generation or UI.
 * The actual server remains the sole identity/registry authority. The caller must
 * obtain independent owner review and trusted pins before constructing an attempt.
 * Never log request, permit, token, fingerprint or exchange values.
 */
public final class IdentityPresentation {
    private static final String APPROVAL_DOMAIN = "family-tracker-independent-enrollment-v1";
    private static final String CHALLENGE_DOMAIN = "family-tracker-local-identity-v1";
    private static final long MAX_SAFE = 9_007_199_254_740_991L;
    private static final Pattern URL = Pattern.compile("[A-Za-z0-9_-]+");
    private static final Pattern TOKEN = Pattern.compile("[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+");
    private static final String NUMBER = "(0|[1-9][0-9]{0,15})";

    public enum Role {
        ALICE("alice"), BOB("bob");
        private final String wire;
        Role(String wire) { this.wire = wire; }
    }

    /** The later Android adapter must sign with the already selected non-exportable key. */
    @FunctionalInterface
    public interface Signer {
        byte[] sign(byte[] message) throws GeneralSecurityException;
    }

    /**
     * Sensitive in-memory result. Explicit serialization for future trusted transport
     * only; no data-class toString, persistence or automatic submission.
     */
    public static final class Exchange {
        private final String json;
        private Exchange(String json) { this.json = json; }
        public String wireJson() { return json; }
        @Override public String toString() { return "IdentityExchange(redacted)"; }
    }

    private enum State { NEW, WAITING, CLOSED }
    private final Role role;
    private final String purpose, publicKey, fingerprint, scope;
    private final long generation;
    private final ECPublicKey device, admin;
    private State state = State.NEW;
    private String nonce, message;
    private long receivedWall, receivedElapsed, serverExpiry, deadline;

    private IdentityPresentation(Role role, String purpose, long generation, String publicKey,
                                 String scope, String adminPublicKey, String expectedFingerprint) {
        this.role = role;
        this.purpose = purpose;
        this.generation = generation;
        this.publicKey = publicKey;
        this.device = p256(publicKey);
        this.fingerprint = hash(device.getEncoded());
        this.scope = scope;
        if (role != null) {
            check(generation == 0 && validId(scope));
            this.admin = p256(adminPublicKey);
            check(!Arrays.equals(admin.getEncoded(), device.getEncoded()));
        } else {
            check(generation >= 1 && generation <= 32 && fingerprint.equals(expectedFingerprint));
            this.admin = null;
        }
    }

    /** Pins must be independently provisioned, never derived from an untrusted permit. */
    public static IdentityPresentation enroll(Role role, String reviewedScope, String adminPublicKey,
                                               String devicePublicKey) {
        check(role != null);
        return new IdentityPresentation(role, "enroll", 0, devicePublicKey, reviewedScope, adminPublicKey, null);
    }

    /** The generation/fingerprint must come from trusted previously committed device metadata. */
    public static IdentityPresentation renew(long generation, String currentFingerprint, String devicePublicKey) {
        return new IdentityPresentation(null, "renew", generation, devicePublicKey, null, null, currentFingerprint);
    }

    public String fingerprint() { return fingerprint; }

    /** Exact existing offline operator request shape. Scope is a separately reviewed pin. */
    public String initialRequestJson() {
        check(role != null);
        return "{\"role\":\"" + role.wire + "\",\"purpose\":\"enroll\",\"generation\":0,\"publicKey\":\"" + publicKey + "\"}";
    }

    /** Exact existing /identity/begin body; no client-claimed account. */
    public String beginRequestJson() {
        return "{\"purpose\":\"" + purpose + "\",\"generation\":" + generation + ",\"publicKey\":\"" + publicKey + "\"}";
    }

    /**
     * Accept exactly one challenge with the existing canonical wire message. Return
     * the nonce for the foreground identity presenter, NOT a verified identity.
     * Wall time is server-comparable; elapsed time is monotonic and bounds UI delay.
     * Clock disagreement fails closed (start a new reviewed attempt after correction).
     */
    public synchronized String acceptChallenge(String serverNonce, String serverMessage, long expiresAt,
                                                long wallNow, long elapsedNow) {
        check(state == State.NEW);
        state = State.CLOSED;
        check(validId(serverNonce) && safeTime(wallNow) && safeTime(expiresAt)
                && expiresAt > wallNow && expiresAt - wallNow <= 60_000
                && elapsedNow >= 0 && elapsedNow <= Long.MAX_VALUE - (expiresAt - wallNow));
        String canonical = "[\"" + CHALLENGE_DOMAIN + "\",\"" + serverNonce + "\",\"" + purpose + "\","
                + generation + ",\"" + fingerprint + "\"," + expiresAt + "]";
        check(encode(utf8(canonical)).equals(serverMessage));
        nonce = serverNonce;
        message = serverMessage;
        receivedWall = wallNow;
        receivedElapsed = elapsedNow;
        serverExpiry = expiresAt;
        deadline = elapsedNow + (expiresAt - wallNow);
        state = State.WAITING;
        return nonce;
    }

    /** Late presenter callbacks after cancellation (including Stop/background) cannot sign. */
    public synchronized void cancel() {
        state = State.CLOSED;
        nonce = null;
        message = null;
    }

    /**
     * Consume before any validation/signing, even on failure. Enrollment requires a
     * locally checked administrator signature against independently provisioned pins;
     * the server independently verifies identity, exact permit, expiry and consumption.
     * The compact token is opaque: no claim is trusted by this client.
     */
    public synchronized Exchange complete(String idToken, String enrollmentPermit, long wallNow,
                                          long elapsedNow, Signer signer) {
        check(state == State.WAITING);
        String currentNonce = nonce, currentMessage = message;
        cancel();
        check(safeTime(wallNow) && wallNow >= receivedWall && wallNow < serverExpiry
                && elapsedNow >= receivedElapsed && elapsedNow < deadline && signer != null);
        check(idToken != null && idToken.length() <= 6000 && TOKEN.matcher(idToken).matches());
        if (role != null) verifyInitialPermit(enrollmentPermit, wallNow);
        else check(enrollmentPermit == null);
        String proof = "[\"" + currentMessage + "\",\"" + hash(utf8(idToken)) + "\""
                + (role != null ? ",\"" + hash(utf8(enrollmentPermit)) + "\"" : "") + "]";
        byte[] proofBytes = utf8(proof);
        byte[] signature;
        try {
            signature = signer.sign(proofBytes.clone());
        } catch (GeneralSecurityException ex) {
            throw rejected();
        }
        check(signature != null && signature.length > 0 && signature.length <= 80);
        check(signatureValid(device, proofBytes, signature));
        return new Exchange("{\"nonce\":\"" + currentNonce + "\",\"idToken\":\"" + idToken + "\",\"signature\":\""
                + encode(signature) + "\"" + (role != null ? ",\"enrollmentApproval\":\"" + enrollmentPermit + "\"" : "") + "}");
    }

    /** Strict canonical initial permit body, checked without trusting claims or allowing other purposes. */
    private void verifyInitialPermit(String permit, long now) {
        check(permit != null && permit.length() <= 2048);
        String[] parts = permit.split("\\.", -1);
        check(parts.length == 2);
        byte[] body = decode(parts[0], 1024), signature = decode(parts[1], 80);
        String prefix = "[\"" + APPROVAL_DOMAIN + "\",\"" + scope + "\",\"";
        String middle = "\",\"lab-" + role.wire + "\",\"" + fingerprint + "\",\"enroll\",0,";
        var match = Pattern.compile(Pattern.quote(prefix) + "([A-Za-z0-9_-]{43})" + Pattern.quote(middle)
                + NUMBER + "," + NUMBER + "\\]").matcher(new String(body, StandardCharsets.US_ASCII));
        check(match.matches() && validId(match.group(1)));
        long issued = Long.parseLong(match.group(2)), expiry = Long.parseLong(match.group(3));
        check(safeTime(issued) && safeTime(expiry) && issued <= now && expiry > now && expiry - issued <= 120_000);
        check(signatureValid(admin, body, signature));
    }

    private static boolean safeTime(long value) { return value >= 0 && value <= MAX_SAFE; }
    private static byte[] utf8(String value) { return value.getBytes(StandardCharsets.UTF_8); }
    private static String encode(byte[] value) { return Base64.getUrlEncoder().withoutPadding().encodeToString(value); }
    private static byte[] decode(String value, int max) {
        check(value != null && value.length() <= max * 2 && URL.matcher(value).matches());
        try {
            byte[] bytes = Base64.getUrlDecoder().decode(value);
            check(bytes.length > 0 && bytes.length <= max && encode(bytes).equals(value));
            return bytes;
        } catch (IllegalArgumentException ex) {
            throw rejected();
        }
    }
    private static boolean validId(String value) {
        try { return value != null && value.length() == 43 && decode(value, 32).length == 32; }
        catch (IllegalArgumentException ex) { return false; }
    }
    private static String hash(byte[] value) {
        try { return encode(MessageDigest.getInstance("SHA-256").digest(value)); }
        catch (GeneralSecurityException ex) { throw rejected(); }
    }
    private static ECPublicKey p256(String encoded) {
        byte[] der = decode(encoded, 256);
        try {
            var key = KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(der));
            check(key instanceof ECPublicKey && Arrays.equals(key.getEncoded(), der));
            var ec = (ECPublicKey) key;
            var params = AlgorithmParameters.getInstance("EC");
            params.init(new ECGenParameterSpec("secp256r1"));
            ECParameterSpec expected = params.getParameterSpec(ECParameterSpec.class), actual = ec.getParams();
            check(expected.getCurve().equals(actual.getCurve()) && expected.getGenerator().equals(actual.getGenerator())
                    && expected.getOrder().equals(actual.getOrder()) && expected.getCofactor() == actual.getCofactor());
            return ec;
        } catch (GeneralSecurityException ex) { throw rejected(); }
    }
    private static boolean signatureValid(ECPublicKey key, byte[] body, byte[] signature) {
        try {
            var verifier = Signature.getInstance("SHA256withECDSA");
            verifier.initVerify(key);
            verifier.update(body);
            return verifier.verify(signature);
        } catch (GeneralSecurityException ex) { return false; }
    }
    private static IllegalArgumentException rejected() { return new IllegalArgumentException("Identity presentation rejected"); }
    private static void check(boolean condition) { if (!condition) throw rejected(); }
}
