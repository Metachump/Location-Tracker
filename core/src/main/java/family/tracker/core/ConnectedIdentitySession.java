package family.tracker.core;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.concurrent.CompletionStage;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Phase 11 synthetic client coordinator. One explicitly started foreground attempt,
 * no endpoint, provider SDK, durable credential/metadata, sharing or location API.
 * Trusted callers MUST cancel on Stop, blur, pause or owner cancellation.
 */
public final class ConnectedIdentitySession {
    private static final long MAX_SAFE=9_007_199_254_740_991L;
    private static final String ID="[A-Za-z0-9_-]{43}", NUMBER="(0|[1-9][0-9]{0,15})";
    private static final String DOMAIN="family-tracker-synthetic-gateway-v1";
    private static final String UUID="[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}";
    private static final Pattern CHALLENGE=Pattern.compile("\\{\"nonce\":\"("+ID+")\",\"message\":\"([A-Za-z0-9_-]{1,2048})\",\"expiresAt\":"+NUMBER+"\\}");
    private static final Pattern GRANT=Pattern.compile("\\{\"credential\":\"("+ID+")\",\"expiresAt\":"+NUMBER+"\\}");
    private static final Pattern STATUS=Pattern.compile("\\{\"revision\":"+NUMBER+",\"pair\":null\\}");

    public enum Stage {
        NEW, BEGIN_SENT, WAITING_FOR_TOKEN, SIGNING_IDENTITY, EXCHANGE_SENT, GRANT_READY,
        GATEWAY_CHALLENGE_SENT, SIGNING_GATEWAY, GATEWAY_EXECUTE_SENT,
        ENROLLMENT_COMMIT_UNVERIFIED, RENEWAL_STATUS_VERIFIED, CLOSED
    }
    public enum Route {
        IDENTITY_BEGIN("/identity/begin"), IDENTITY_EXCHANGE("/identity/exchange"),
        CHALLENGE("/challenge"), EXECUTE("/execute");
        private final String path;
        Route(String path){this.path=path;}
        public String path(){return path;}
    }
    /** Redacted, explicit in-memory wire payload. Never log or persist it. */
    public static final class Request {
        private final Route route; private final String body, bearer;
        private Request(Route route,String body,String bearer){this.route=route;this.body=body;this.bearer=bearer;}
        public Route route(){return route;}
        public String body(){return body;}
        public String bearer(){return bearer;}
        @Override public String toString(){return "ConnectedIdentityRequest(redacted)";}
    }
    public static final class Reply {
        private final int status; private final String contentType, body;
        public Reply(int status,String contentType,String body){this.status=status;this.contentType=contentType;this.body=body;}
        @Override public String toString(){return "ConnectedIdentityReply(redacted)";}
    }
    /**
     * Trusted transport port, not a real network client. submit MUST hand off
     * promptly, without blocking or re-entering this session. The session holds
     * its lifecycle lock at submission. Once submitted, a remote operation may
     * already have happened; cancellation cannot undo it and never retries it.
     * Future adapter must enforce fixed destination, TLS, no redirects, body/IO
     * bounds and no logging. No real transport is installed by this class.
     */
    @FunctionalInterface public interface Transport { CompletionStage<Reply> submit(Request request); }
    public static final class Time {
        private final long wall,elapsed;
        public Time(long wall,long elapsed){this.wall=wall;this.elapsed=elapsed;}
    }
    @FunctionalInterface public interface Clock { Time now(); }

    private final IdentityPresentation identity;
    private final String role,publicKey,fingerprint,requestJson,requestDigest;
    private final long generation;
    private final IdentityPresentation.Signer signer;
    private final Clock clock;
    private final Transport transport;
    private Stage stage=Stage.NEW;
    private long lastWall=-1,lastElapsed=-1,identityExpiry,identityDeadline,grantExpiry,grantDeadline;
    private String credential;

    private ConnectedIdentitySession(IdentityPresentation presentation, IdentityPresentation.Role role,
                                     long generation,String publicKey, IdentityPresentation.Signer signer,
                                     Clock clock,Transport transport){
        check(role!=null&&signer!=null&&clock!=null&&transport!=null);
        this.identity=presentation;this.role=role==IdentityPresentation.Role.ALICE?"lab-alice":"lab-bob";
        this.generation=generation;this.publicKey=publicKey;this.fingerprint=presentation.fingerprint();
        this.signer=signer;this.clock=clock;this.transport=transport;
        boolean enroll=generation==0;
        requestJson=enroll?"{\"operation\":\"enroll\",\"generation\":0,\"publicKey\":\""+publicKey+"\"}"
                :"{\"operation\":\"status\",\"generation\":"+generation+"}";
        requestDigest=hash(enroll?"[\"enroll\",0,\""+fingerprint+"\",null,[]]"
                :"[\"status\","+generation+",null,null,[]]");
    }
    public static ConnectedIdentitySession enroll(IdentityPresentation.Role role,String scope,String adminKey,
                                                  String publicKey,IdentityPresentation.Signer signer,Clock clock,Transport transport){
        return new ConnectedIdentitySession(IdentityPresentation.enroll(role,scope,adminKey,publicKey),
                role,0,publicKey,signer,clock,transport);
    }
    public static ConnectedIdentitySession renew(IdentityPresentation.Role role,long generation,String fingerprint,
                                                 String publicKey,IdentityPresentation.Signer signer,Clock clock,Transport transport){
        return new ConnectedIdentitySession(IdentityPresentation.renew(generation,fingerprint,publicKey),
                role,generation,publicKey,signer,clock,transport);
    }
    public synchronized Stage stage(){return stage;}
    public boolean sharingEnabled(){return false;}
    public synchronized void cancel(){closeLocked();}
    private void closeLocked(){
        Stage old=stage;stage=Stage.CLOSED;credential=null;grantExpiry=0;grantDeadline=0;
        // IdentityPresentation consumes before invoking signer. Never wait on
        // its monitor while a potentially slow Keystore signer is in progress.
        if(old==Stage.NEW||old==Stage.BEGIN_SENT||old==Stage.WAITING_FOR_TOKEN)identity.cancel();
    }
    private synchronized IllegalStateException fail(){closeLocked();return rejected();}
    private static IllegalStateException rejected(){return new IllegalStateException("Connected identity unavailable");}
    private static void check(boolean condition){if(!condition)throw rejected();}
    private void require(Stage expected){check(stage==expected);}
    private Time timeLocked(){
        Time t=clock.now();check(t!=null&&t.wall>=0&&t.wall<=MAX_SAFE&&t.elapsed>=0&&t.wall>=lastWall&&t.elapsed>=lastElapsed);
        lastWall=t.wall;lastElapsed=t.elapsed;return t;
    }
    private static long deadline(Time t,long expires,long maximum){
        check(expires>t.wall&&expires<=MAX_SAFE&&expires-t.wall<=maximum&&t.elapsed<=Long.MAX_VALUE-(expires-t.wall));
        return t.elapsed+(expires-t.wall);
    }
    private void identityLive(Time t){check(t.wall<identityExpiry&&t.elapsed<identityDeadline);}
    private void grantLive(Time t){check(credential!=null&&t.wall<grantExpiry&&t.elapsed<grantDeadline);}

    // Only called with monitor held, after an exact transition and time check.
    private CompletionStage<Reply> sendLocked(Route route,String json,String bearer){
        check(json.length()<=8192);
        CompletionStage<Reply> response=transport.submit(new Request(route,json,bearer));
        check(response!=null);
        return response;
    }
    private <T> CompletionStage<T> receive(CompletionStage<Reply> pending,Function<String,T> continuation){
        return pending.handle((reply,error)->{
            try{
                check(error==null&&reply!=null&&reply.status==200&&"application/json".equals(reply.contentType)
                        &&reply.body!=null&&reply.body.length()<=8192);
                return continuation.apply(reply.body);
            }catch(RuntimeException rejected){throw fail();}
        });
    }

    /** First request; returns only nonce, not an identity or credential. */
    public CompletionStage<String> begin(){
        try{
            CompletionStage<Reply> pending;
            synchronized(this){require(Stage.NEW);timeLocked();stage=Stage.BEGIN_SENT;
                pending=sendLocked(Route.IDENTITY_BEGIN,identity.beginRequestJson(),null);}
            return receive(pending,body->{
                synchronized(this){
                    require(Stage.BEGIN_SENT);Time t=timeLocked();Matcher m=match(CHALLENGE,body);
                    long expiry=number(m.group(3));
                    String nonce=identity.acceptChallenge(m.group(1),m.group(2),expiry,t.wall,t.elapsed);
                    identityDeadline=deadline(t,expiry,60_000);identityExpiry=expiry;
                    stage=Stage.WAITING_FOR_TOKEN;return nonce;
                }
            });
        }catch(RuntimeException e){throw fail();}
    }

    /** Invoke from an off-UI worker for signing. Opaque foreground provider token only. */
    public CompletionStage<Stage> complete(String idToken,String enrollmentPermit){
        try{
            Time t;
            synchronized(this){require(Stage.WAITING_FOR_TOKEN);t=timeLocked();identityLive(t);stage=Stage.SIGNING_IDENTITY;}
            var exchange=identity.complete(idToken,enrollmentPermit,t.wall,t.elapsed,message->{
                synchronized(this){require(Stage.SIGNING_IDENTITY);identityLive(timeLocked());}
                return signer.sign(message);
            });
            CompletionStage<Reply> pending;
            synchronized(this){
                require(Stage.SIGNING_IDENTITY);identityLive(timeLocked());stage=Stage.EXCHANGE_SENT;
                pending=sendLocked(Route.IDENTITY_EXCHANGE,exchange.wireJson(),null);
            }
            return receive(pending,body->{
                synchronized(this){
                    require(Stage.EXCHANGE_SENT);Time now=timeLocked();identityLive(now);
                    Matcher m=match(GRANT,body);String token=m.group(1);check(validId(token));
                    long expiry=number(m.group(2));grantDeadline=deadline(now,expiry,300_000);grantExpiry=expiry;
                    credential=token;stage=Stage.GRANT_READY;return stage;
                }
            });
        }catch(RuntimeException e){throw fail();}
    }

    /**
     * Call from an off-UI worker; initial grant is restricted to signed enrollment; renewal only to signed
     * read-only status. Pairing, sharing, replacement and all report routes absent.
     * Initial success is NOT a trusted commit receipt; do not persist or renew
     * from it until an independent authenticated registry receipt is implemented.
     */
    public CompletionStage<Stage> checkRegistry(){
        try{
            CompletionStage<Reply> pending;
            synchronized(this){
                require(Stage.GRANT_READY);grantLive(timeLocked());stage=Stage.GATEWAY_CHALLENGE_SENT;
                pending=sendLocked(Route.CHALLENGE,"{\"request\":"+requestJson+"}",credential);
            }
            return receive(pending,body->{
                String nonce,message;long expiry,proofDeadline;
                synchronized(this){
                    require(Stage.GATEWAY_CHALLENGE_SENT);Time t=timeLocked();grantLive(t);
                    Matcher m=match(CHALLENGE,body);nonce=m.group(1);message=m.group(2);expiry=number(m.group(3));
                    check(validId(nonce)&&expiry<=grantExpiry);
                    proofDeadline=deadline(t,expiry,15_000);
                    validateGatewayMessage(nonce,message,expiry,t);
                    stage=Stage.SIGNING_GATEWAY;
                }
                byte[] bytes=decode(message,1536), signature;
                synchronized(this){require(Stage.SIGNING_GATEWAY);Time t=timeLocked();grantLive(t);
                    check(t.wall<expiry&&t.elapsed<proofDeadline);}
                try{signature=signer.sign(bytes.clone());}catch(GeneralSecurityException e){throw rejected();}
                check(signature!=null&&signature.length>0&&signature.length<=80&&verifySignature(bytes,signature));
                CompletionStage<Reply> execution;
                synchronized(this){
                    require(Stage.SIGNING_GATEWAY);Time t=timeLocked();grantLive(t);
                    check(t.wall<expiry&&t.elapsed<proofDeadline);stage=Stage.GATEWAY_EXECUTE_SENT;
                    execution=sendLocked(Route.EXECUTE,"{\"request\":"+requestJson+",\"nonce\":\""+nonce+"\",\"signature\":\""+encode(signature)+"\"}",credential);
                }
                return receive(execution,result->{
                    synchronized(this){
                        require(Stage.GATEWAY_EXECUTE_SENT);Time t=timeLocked();grantLive(t);
                        check(t.wall<expiry&&t.elapsed<proofDeadline);
                        if(generation==0){
                            check(result.equals("{\"generation\":1}"));stage=Stage.ENROLLMENT_COMMIT_UNVERIFIED;
                        }else{
                            // Phase 11 first slice supports only a no-pair status.
                            // Future reviewed parser must handle revoked/paired status.
                            check(number(match(STATUS,result).group(1))<=Integer.MAX_VALUE);
                            stage=Stage.RENEWAL_STATUS_VERIFIED;
                        }
                        credential=null;grantDeadline=0;grantExpiry=0;return stage;
                    }
                });
            }).thenCompose(Function.identity());
        }catch(RuntimeException e){throw fail();}
    }

    private void validateGatewayMessage(String nonce,String encoded,long expiry,Time now){
        byte[] bytes=decode(encoded,1536);
        String prefix="[\""+DOMAIN+"\",\"";
        String afterUuid="\",\""+nonce+"\",";
        String suffix=",\""+role+"\",\""+hash(credential)+"\",\""+requestDigest+"\",\""+fingerprint+"\"]";
        Pattern p=Pattern.compile(Pattern.quote(prefix)+"("+UUID+")"+Pattern.quote(afterUuid)+NUMBER+","+NUMBER+Pattern.quote(suffix));
        Matcher m=match(p,new String(bytes,StandardCharsets.US_ASCII));
        long issued=number(m.group(2)), end=number(m.group(3));
        check(issued<=now.wall&&end==expiry&&end>issued&&end-issued<=15_000);
    }
    private boolean verifySignature(byte[] bytes,byte[] signature){
        try{
            PublicKey key=KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(decode(publicKey,256)));
            Signature verifier=Signature.getInstance("SHA256withECDSA");verifier.initVerify(key);verifier.update(bytes);
            return verifier.verify(signature);
        }catch(GeneralSecurityException e){return false;}
    }
    private static Matcher match(Pattern p,String value){Matcher m=p.matcher(value);check(m.matches());return m;}
    private static long number(String v){long x=Long.parseLong(v);check(x>=0&&x<=MAX_SAFE);return x;}
    private static String hash(String v){
        try{return encode(MessageDigest.getInstance("SHA-256").digest(v.getBytes(StandardCharsets.UTF_8)));}
        catch(GeneralSecurityException e){throw rejected();}
    }
    private static byte[] decode(String v,int max){
        check(v!=null&&v.length()<=max*2&&v.matches("[A-Za-z0-9_-]+"));
        byte[] b=Base64.getUrlDecoder().decode(v);check(b.length>0&&b.length<=max&&encode(b).equals(v));return b;
    }
    private static boolean validId(String v){return v!=null&&v.length()==43&&decode(v,32).length==32;}
    private static String encode(byte[] b){return Base64.getUrlEncoder().withoutPadding().encodeToString(b);}
}
