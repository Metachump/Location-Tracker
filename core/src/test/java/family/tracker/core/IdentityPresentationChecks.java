package family.tracker.core;

import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.spec.ECGenParameterSpec;
import java.util.Arrays;
import java.util.Base64;
import java.util.function.BiConsumer;

/** Disposable test keys and fictional compact token. No provider access or real credentials. */
public final class IdentityPresentationChecks {
    private static final long NOW = 1_700_000_000_000L, ELAPSED = 10_000L, EXPIRES = NOW + 60_000L;
    private static final String TOKEN = "ZmljdGlvbmFs.dW52ZXJpZmllZA.c3ludGhldGlj";
    private static final String NONCE = hash("fictional nonce"), SCOPE = hash("fictional scope");
    private static final String ID = hash("fictional approval id");
    private static final KeyPair DEVICE = ec("secp256r1"), ADMIN = ec("secp256r1"), OTHER = ec("secp256r1");
    private static final String DEVICE_KEY = encode(DEVICE.getPublic().getEncoded()), ADMIN_KEY = encode(ADMIN.getPublic().getEncoded());
    private static final String FP = hash(DEVICE.getPublic().getEncoded());

    public static void main(String[] args) {
        run((name, check) -> {check.run(); System.out.println("PASS " + name);});
    }

    public static void run(BiConsumer<String, Runnable> test) {
        test.accept("identity exact initial and renewal request contracts", () -> {
            var initial = enroll();
            check(initial.fingerprint().equals(FP));
            check(initial.initialRequestJson().equals("{\"role\":\"alice\",\"purpose\":\"enroll\",\"generation\":0,\"publicKey\":\"" + DEVICE_KEY + "\"}"));
            check(initial.beginRequestJson().equals("{\"purpose\":\"enroll\",\"generation\":0,\"publicKey\":\"" + DEVICE_KEY + "\"}"));
            var renewal = renew();
            check(renewal.beginRequestJson().equals("{\"purpose\":\"renew\",\"generation\":7,\"publicKey\":\"" + DEVICE_KEY + "\"}"));
            denied(renewal::initialRequestJson);
        });
        test.accept("identity pins and canonical P-256 key validation", () -> {
            denied(() -> IdentityPresentation.enroll(null, SCOPE, ADMIN_KEY, DEVICE_KEY));
            denied(() -> IdentityPresentation.enroll(IdentityPresentation.Role.ALICE, "wrong", ADMIN_KEY, DEVICE_KEY));
            denied(() -> IdentityPresentation.enroll(IdentityPresentation.Role.ALICE, SCOPE, DEVICE_KEY, DEVICE_KEY));
            denied(() -> IdentityPresentation.enroll(IdentityPresentation.Role.ALICE, SCOPE, ADMIN_KEY, DEVICE_KEY + "="));
            denied(() -> IdentityPresentation.enroll(IdentityPresentation.Role.ALICE, SCOPE, ADMIN_KEY,
                    encode(ec("secp384r1").getPublic().getEncoded())));
            denied(() -> IdentityPresentation.renew(7, hash("wrong key"), DEVICE_KEY));
            denied(() -> IdentityPresentation.renew(0, FP, DEVICE_KEY));
            denied(() -> IdentityPresentation.renew(33, FP, DEVICE_KEY));
        });
        test.accept("identity challenge exact binding to nonce operation key generation and expiry", () -> {
            String message = challenge(NONCE, "enroll", 0, FP, EXPIRES);
            check(enroll().acceptChallenge(NONCE, message, EXPIRES, NOW, ELAPSED).equals(NONCE));
            for (String altered : new String[]{
                    challenge(hash("other nonce"), "enroll", 0, FP, EXPIRES),
                    challenge(NONCE, "renew", 0, FP, EXPIRES),
                    challenge(NONCE, "enroll", 1, FP, EXPIRES),
                    challenge(NONCE, "enroll", 0, hash("other key"), EXPIRES),
                    challenge(NONCE, "enroll", 0, FP, EXPIRES-1), message + "="}) {
                var p = enroll();
                denied(() -> p.acceptChallenge(NONCE, altered, EXPIRES, NOW, ELAPSED));
                denied(() -> p.acceptChallenge(NONCE, message, EXPIRES, NOW, ELAPSED));
            }
        });
        test.accept("identity challenge clock and lifetime bounds", () -> {
            denied(() -> enroll().acceptChallenge(NONCE, challenge(NONCE, "enroll", 0, FP, NOW), NOW, NOW, ELAPSED));
            denied(() -> enroll().acceptChallenge(NONCE, challenge(NONCE, "enroll", 0, FP, EXPIRES+1), EXPIRES+1, NOW, ELAPSED));
            denied(() -> enroll().acceptChallenge(NONCE, challenge(NONCE, "enroll", 0, FP, EXPIRES), EXPIRES, NOW, Long.MAX_VALUE));
        });
        test.accept("identity enrollment proves exact token and permit hashes without trusting token claims", () -> {
            var p = waiting(enroll(), "enroll", 0);
            String permit = permit(SCOPE, "alice", FP, "enroll", 0, NOW, NOW+120_000, ADMIN);
            var exchange = p.complete(TOKEN, permit, NOW+1, ELAPSED+1, body -> {
                check(Arrays.equals(body, utf8("[\"" + challenge(NONCE,"enroll",0,FP,EXPIRES) + "\",\""
                        + hash(TOKEN) + "\",\"" + hash(permit) + "\"]")));
                return sign(DEVICE, body);
            });
            check(exchange.wireJson().startsWith("{\"nonce\":\"" + NONCE + "\",\"idToken\":\"" + TOKEN + "\",\"signature\":\""));
            check(exchange.wireJson().endsWith("\",\"enrollmentApproval\":\"" + permit + "\"}"));
            check(!exchange.toString().contains(TOKEN) && !exchange.toString().contains(permit));
            denied(() -> p.complete(TOKEN, permit, NOW+1, ELAPSED+1, IdentityPresentationChecks::deviceSign));
        });
        test.accept("identity renewal has no approval and signs the legacy two-element proof", () -> {
            var p = waiting(renew(), "renew", 7);
            var exchange = p.complete(TOKEN, null, NOW+1, ELAPSED+1, body -> {
                check(Arrays.equals(body, utf8("[\"" + challenge(NONCE,"renew",7,FP,EXPIRES) + "\",\"" + hash(TOKEN) + "\"]")));
                return sign(DEVICE, body);
            });
            check(!exchange.wireJson().contains("enrollmentApproval"));
            denied(() -> waiting(renew(), "renew", 7).complete(TOKEN, "unwanted", NOW+1, ELAPSED+1, IdentityPresentationChecks::unexpectedSign));
        });
        test.accept("identity permit rejects wrong scope role key purpose generation signer and time", () -> {
            for (String invalid : new String[]{
                    null,
                    permit(hash("other"), "alice", FP, "enroll",0,NOW,NOW+120_000,ADMIN),
                    permit(SCOPE,"bob",FP,"enroll",0,NOW,NOW+120_000,ADMIN),
                    permit(SCOPE,"alice",hash("other key"),"enroll",0,NOW,NOW+120_000,ADMIN),
                    permit(SCOPE,"alice",FP,"replace",0,NOW,NOW+120_000,ADMIN),
                    permit(SCOPE,"alice",FP,"enroll",1,NOW,NOW+120_000,ADMIN),
                    permit(SCOPE,"alice",FP,"enroll",0,NOW,NOW+120_000,OTHER),
                    permit(SCOPE,"alice",FP,"enroll",0,NOW+2,NOW+120_000,ADMIN),
                    permit(SCOPE,"alice",FP,"enroll",0,NOW-120_000,NOW,ADMIN),
                    permit(SCOPE,"alice",FP,"enroll",0,NOW,NOW+120_001,ADMIN),
                    permit(SCOPE,"alice",FP,"enroll",0,NOW,NOW+120_000,ADMIN)+"="}) {
                var p = waiting(enroll(), "enroll", 0);
                denied(() -> p.complete(TOKEN, invalid, NOW+1, ELAPSED+1, IdentityPresentationChecks::unexpectedSign));
                denied(() -> p.complete(TOKEN, invalid, NOW+1, ELAPSED+1, IdentityPresentationChecks::unexpectedSign));
            }
        });
        test.accept("identity rejects stale callback wall rollback elapsed rollback or deadline expiry", () -> {
            for (long[] clock : new long[][]{{NOW-1,ELAPSED+1},{NOW+1,ELAPSED-1},{EXPIRES,ELAPSED+1},{NOW+1,ELAPSED+60_000}}) {
                var p = waiting(renew(),"renew",7);
                denied(() -> p.complete(TOKEN,null,clock[0],clock[1],IdentityPresentationChecks::unexpectedSign));
            }
        });
        test.accept("identity cancellation and one active challenge per explicit request", () -> {
            var p = waiting(renew(),"renew",7);
            denied(() -> p.acceptChallenge(NONCE,challenge(NONCE,"renew",7,FP,EXPIRES),EXPIRES,NOW,ELAPSED));
            p.cancel();
            p.cancel();
            denied(() -> p.complete(TOKEN,null,NOW+1,ELAPSED+1,IdentityPresentationChecks::unexpectedSign));
            var cancelled = renew();
            cancelled.cancel();
            denied(() -> cancelled.acceptChallenge(NONCE,challenge(NONCE,"renew",7,FP,EXPIRES),EXPIRES,NOW,ELAPSED));
        });
        test.accept("identity rejects malformed token or failed or wrong device signature before exchange", () -> {
            for (String token : new String[]{null,"not a token","a.b.c\"","a.b.c.d","x".repeat(6001)}) {
                denied(() -> waiting(renew(),"renew",7).complete(token,null,NOW+1,ELAPSED+1,IdentityPresentationChecks::unexpectedSign));
            }
            var p = waiting(renew(),"renew",7);
            denied(() -> p.complete(TOKEN,null,NOW+1,ELAPSED+1,body->sign(OTHER,body)));
            denied(() -> p.complete(TOKEN,null,NOW+1,ELAPSED+1,IdentityPresentationChecks::deviceSign));
            denied(() -> waiting(renew(),"renew",7).complete(TOKEN,null,NOW+1,ELAPSED+1,body->{throw new GeneralSecurityException("fictional failure");}));
            denied(() -> waiting(renew(),"renew",7).complete(TOKEN,null,NOW+1,ELAPSED+1,body->new byte[]{1,2,3}));
        });
    }

    private static IdentityPresentation enroll() {
        return IdentityPresentation.enroll(IdentityPresentation.Role.ALICE,SCOPE,ADMIN_KEY,DEVICE_KEY);
    }
    private static IdentityPresentation renew() { return IdentityPresentation.renew(7,FP,DEVICE_KEY); }
    private static IdentityPresentation waiting(IdentityPresentation p,String purpose,long generation) {
        p.acceptChallenge(NONCE,challenge(NONCE,purpose,generation,FP,EXPIRES),EXPIRES,NOW,ELAPSED);
        return p;
    }
    private static String challenge(String nonce,String purpose,long generation,String fp,long expiry) {
        return encode(utf8("[\"family-tracker-local-identity-v1\",\"" + nonce + "\",\"" + purpose + "\","
                + generation + ",\"" + fp + "\"," + expiry + "]"));
    }
    private static String permit(String scope,String role,String fp,String purpose,int generation,long issued,long expiry,KeyPair signer) {
        byte[] body = utf8("[\"family-tracker-independent-enrollment-v1\",\"" + scope + "\",\"" + ID + "\",\"lab-"
                + role + "\",\"" + fp + "\",\"" + purpose + "\"," + generation + "," + issued + "," + expiry + "]");
        return encode(body)+"."+encode(sign(signer,body));
    }
    private static byte[] deviceSign(byte[] message) { return sign(DEVICE,message); }
    private static byte[] unexpectedSign(byte[] message) { throw new AssertionError("signer invoked on invalid input"); }
    private static byte[] sign(KeyPair pair,byte[] message) {
        try {
            var signer = Signature.getInstance("SHA256withECDSA");
            signer.initSign(pair.getPrivate());signer.update(message);return signer.sign();
        } catch (GeneralSecurityException e) { throw new AssertionError(e); }
    }
    private static KeyPair ec(String curve) {
        try {
            var generator = KeyPairGenerator.getInstance("EC");
            generator.initialize(new ECGenParameterSpec(curve));return generator.generateKeyPair();
        } catch (GeneralSecurityException e) { throw new AssertionError(e); }
    }
    private static byte[] utf8(String s) { return s.getBytes(StandardCharsets.UTF_8); }
    private static String encode(byte[] s) { return Base64.getUrlEncoder().withoutPadding().encodeToString(s); }
    private static String hash(String s) { return hash(utf8(s)); }
    private static String hash(byte[] s) {
        try { return encode(MessageDigest.getInstance("SHA-256").digest(s)); }
        catch (GeneralSecurityException e) { throw new AssertionError(e); }
    }
    private static void denied(Runnable action) {
        try { action.run(); throw new AssertionError("expected denial"); }
        catch (IllegalArgumentException expected) { check(expected.getMessage().equals("Identity presentation rejected")); }
    }
    private static void check(boolean value) { if (!value) throw new AssertionError("identity check failed"); }
}
