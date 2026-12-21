package family.tracker.core;

import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.spec.ECGenParameterSpec;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiConsumer;
import static family.tracker.core.ConnectedIdentitySession.Route.*;
import static family.tracker.core.ConnectedIdentitySession.Stage.*;

/** Fictional transport/race checks; never use real credentials or a live URL. */
public final class ConnectedIdentityChecks {
    private static final long NOW=1_700_000_000_000L;
    private static final String TOKEN="ZmljdGlvbmFs.dW52ZXJpZmllZA.c3ludGhldGlj", NONCE=hash("nonce"),
        GNONCE=hash("gateway nonce"), SCOPE=hash("scope"), CREDENTIAL=hash("fictional grant");
    private static final KeyPair DEVICE=ec(),ADMIN=ec(),OTHER=ec();
    private static final String KEY=encode(DEVICE.getPublic().getEncoded()), ADMIN_KEY=encode(ADMIN.getPublic().getEncoded()),
        FP=hash(DEVICE.getPublic().getEncoded());
    private static final String INSTANCE="01234567-0123-4567-89ab-0123456789ab";
    private static final class Fixture {
        long wall=NOW, elapsed=1_000;
        final List<ConnectedIdentitySession.Request> requests=new ArrayList<>();
        CompletableFuture<ConnectedIdentitySession.Reply> response;
        final AtomicInteger signs=new AtomicInteger();
        final ConnectedIdentitySession session;
        final long generation;
        Fixture(long generation){this(generation,(bytes)->sign(DEVICE,bytes));}
        Fixture(long generation,IdentityPresentation.Signer signer){
            this.generation=generation;
            ConnectedIdentitySession.Transport port=r->{
                requests.add(r);response=new CompletableFuture<>();return response;
            };
            IdentityPresentation.Signer count=bytes->{signs.incrementAndGet();return signer.sign(bytes);};
            var clock=(ConnectedIdentitySession.Clock)()->new ConnectedIdentitySession.Time(wall,elapsed);
            session=generation==0?ConnectedIdentitySession.enroll(IdentityPresentation.Role.ALICE,SCOPE,ADMIN_KEY,KEY,count,clock,port)
                :ConnectedIdentitySession.renew(IdentityPresentation.Role.ALICE,generation,FP,KEY,count,clock,port);
        }
        void reply(String body){response.complete(new ConnectedIdentitySession.Reply(200,"application/json",body));}
        void begin(){
            var nonce=session.begin();check(requests.get(0).route()==IDENTITY_BEGIN);
            check(requests.get(0).bearer()==null);
            reply(identityChallenge(generation));check(nonce.toCompletableFuture().join().equals(NONCE));
            check(session.stage()==WAITING_FOR_TOKEN);
        }
        void grant(){
            begin();var result=session.complete(TOKEN,generation==0?permit():null);
            check(requests.get(1).route()==IDENTITY_EXCHANGE&&requests.get(1).bearer()==null);
            reply(grantBody(NOW+90_000));check(result.toCompletableFuture().join()==GRANT_READY);
        }
        void gateway(String result){
            var terminal=session.checkRegistry();check(requests.get(2).route()==CHALLENGE);
            check(requests.get(2).bearer().equals(CREDENTIAL));reply(gatewayChallenge(generation,"lab-alice",CREDENTIAL,FP,NOW,NOW+15_000));
            check(requests.get(3).route()==EXECUTE&&requests.get(3).bearer().equals(CREDENTIAL));
            check(requests.get(3).body().contains("\"nonce\":\""+GNONCE+"\""));
            reply(result);check(terminal.toCompletableFuture().join()==(generation==0?ENROLLMENT_COMMIT_UNVERIFIED:RENEWAL_STATUS_VERIFIED));
            check(signs.get()==2&&!session.sharingEnabled());
        }
    }
    public static void main(String[] args){run((name,check)->{check.run();System.out.println("PASS "+name);});}
    public static void run(BiConsumer<String,Runnable> test){
        test.accept("connected enrollment grant only signs enrollment; commit response remains unverified",()->{
            var f=new Fixture(0);f.grant();check(f.requests.get(1).body().contains("enrollmentApproval"));
            f.gateway("{\"generation\":1}");check(f.requests.get(2).body().equals("{\"request\":{\"operation\":\"enroll\",\"generation\":0,\"publicKey\":\""+KEY+"\"}}"));
            check(!f.requests.get(1).toString().contains(TOKEN));check(!f.requests.get(3).toString().contains(CREDENTIAL));
            denied(()->f.session.checkRegistry());check(f.requests.size()==4);
        });
        test.accept("connected renewal only status and never sharing or enrollment permit",()->{
            var f=new Fixture(7);f.grant();check(!f.requests.get(1).body().contains("enrollmentApproval"));
            f.gateway("{\"revision\":0,\"pair\":null}");check(f.requests.get(2).body().equals("{\"request\":{\"operation\":\"status\",\"generation\":7}}"));
        });
        test.accept("cancel before submission or late identity begin response is denied",()->{
            var a=new Fixture(0);a.session.cancel();denied(a.session::begin);check(a.requests.isEmpty());
            var f=new Fixture(0);var p=f.session.begin();f.session.cancel();f.reply(identityChallenge(0));
            denied(()->p.toCompletableFuture().join());check(f.requests.size()==1&&f.signs.get()==0);
        });
        test.accept("cancel after nonce rejects late provider callback without signing",()->{
            var f=new Fixture(0);f.begin();f.session.cancel();denied(()->f.session.complete(TOKEN,permit()));
            check(f.requests.size()==1&&f.signs.get()==0);
        });
        test.accept("cancel while identity signer is blocked returns promptly and prevents exchange",()->{
            var entered=new CountDownLatch(1);var release=new CountDownLatch(1);
            var f=new Fixture(0,bytes->{entered.countDown();await(release);return sign(DEVICE,bytes);});
            f.begin();var task=CompletableFuture.runAsync(()->denied(()->f.session.complete(TOKEN,permit())));
            await(entered);var stop=CompletableFuture.runAsync(f.session::cancel);
            try{stop.get(3,TimeUnit.SECONDS);}catch(Exception e){throw new AssertionError("cancel blocked",e);}
            finally{release.countDown();}
            task.join();check(f.session.stage()==CLOSED&&f.requests.size()==1);
        });
        test.accept("cancel while exchange response in flight drops grant and forbids further requests",()->{
            var f=new Fixture(0);f.begin();var p=f.session.complete(TOKEN,permit());f.session.cancel();
            f.reply(grantBody(NOW+90_000));denied(()->p.toCompletableFuture().join());
            denied(f.session::checkRegistry);check(f.requests.size()==2);
        });
        test.accept("denied, redirected, oversized or noncanonical response never falls back",()->{
            for(var reply:List.of(new ConnectedIdentitySession.Reply(403,"application/json",identityChallenge(0)),
                new ConnectedIdentitySession.Reply(302,"application/json",identityChallenge(0)),
                new ConnectedIdentitySession.Reply(200,"text/plain",identityChallenge(0)),
                new ConnectedIdentitySession.Reply(200,"application/json","x".repeat(8193)),
                new ConnectedIdentitySession.Reply(200,"application/json",identityChallenge(0).replace("{","{\"extra\":0,")))){
                var f=new Fixture(0);var p=f.session.begin();f.response.complete(reply);denied(()->p.toCompletableFuture().join());
                check(f.signs.get()==0&&f.session.stage()==CLOSED);
            }
        });
        test.accept("expired or excessive grant and elapsed/wall rollback fail closed",()->{
            for(long expiry:new long[]{NOW,NOW+300_001}){
                var f=new Fixture(0);f.begin();var p=f.session.complete(TOKEN,permit());f.reply(grantBody(expiry));
                denied(()->p.toCompletableFuture().join());check(f.requests.size()==2);
            }
            var f=new Fixture(0);f.grant();f.elapsed+=90_000;denied(f.session::checkRegistry);check(f.requests.size()==2);
            var b=new Fixture(0);b.grant();b.wall--;denied(b.session::checkRegistry);check(b.requests.size()==2);
        });
        test.accept("gateway proof binds role, grant hash, key, request, time and nonce before signing",()->{
            for(String wrong:List.of(
                gatewayChallenge(0,"lab-bob",CREDENTIAL,FP,NOW,NOW+15_000),
                gatewayChallenge(0,"lab-alice",hash("different credential"),FP,NOW,NOW+15_000),
                gatewayChallenge(0,"lab-alice",CREDENTIAL,hash("different fingerprint"),NOW,NOW+15_000),
                gatewayChallenge(7,"lab-alice",CREDENTIAL,FP,NOW,NOW+15_000),
                gatewayChallenge(0,"lab-alice",CREDENTIAL,FP,NOW+1,NOW+15_000),
                gatewayChallenge(0,"lab-alice",CREDENTIAL,FP,NOW,NOW+15_001),
                gatewayChallenge(0,"lab-alice",CREDENTIAL,FP,NOW,NOW+15_000).replace(GNONCE,hash("different nonce")))){
                var f=new Fixture(0);f.grant();var p=f.session.checkRegistry();f.reply(wrong);
                denied(()->p.toCompletableFuture().join());check(f.signs.get()==1&&f.requests.size()==3);
            }
        });
        test.accept("gateway signing cancellation prevents signed execute",()->{
            final Fixture[] f=new Fixture[1];AtomicInteger count=new AtomicInteger();
            f[0]=new Fixture(0,bytes->{if(count.incrementAndGet()==2)f[0].session.cancel();return sign(DEVICE,bytes);});
            f[0].grant();var p=f[0].session.checkRegistry();f[0].reply(gatewayChallenge(0,"lab-alice",CREDENTIAL,FP,NOW,NOW+15_000));
            denied(()->p.toCompletableFuture().join());check(f[0].requests.size()==3);
        });
        test.accept("wrong gateway signature and paired status deny without fallback",()->{
            var c=new AtomicInteger();var f=new Fixture(0,bytes->sign(c.incrementAndGet()==2?OTHER:DEVICE,bytes));
            f.grant();var p=f.session.checkRegistry();f.reply(gatewayChallenge(0,"lab-alice",CREDENTIAL,FP,NOW,NOW+15_000));
            denied(()->p.toCompletableFuture().join());check(f.requests.size()==3);
            var b=new Fixture(7);b.grant();var q=b.session.checkRegistry();b.reply(gatewayChallenge(7,"lab-alice",CREDENTIAL,FP,NOW,NOW+15_000));
            b.reply("{\"revision\":1,\"pair\":{}}");denied(()->q.toCompletableFuture().join());check(!b.session.sharingEnabled());
        });
        test.accept("lost execute response or cancellation never replays signed request",()->{
            var f=new Fixture(0);f.grant();var p=f.session.checkRegistry();f.reply(gatewayChallenge(0,"lab-alice",CREDENTIAL,FP,NOW,NOW+15_000));
            check(f.requests.size()==4);f.response.completeExceptionally(new IllegalStateException("fixture failure"));
            denied(()->p.toCompletableFuture().join());denied(f.session::checkRegistry);check(f.requests.size()==4);
            var b=new Fixture(0);b.grant();var q=b.session.checkRegistry();b.reply(gatewayChallenge(0,"lab-alice",CREDENTIAL,FP,NOW,NOW+15_000));
            b.session.cancel();b.reply("{\"generation\":1}");denied(()->q.toCompletableFuture().join());check(b.requests.size()==4);
        });
    }
    private static String identityChallenge(long g){
        long e=NOW+60_000;String msg="[\"family-tracker-local-identity-v1\",\""+NONCE+"\",\""+(g==0?"enroll":"renew")+"\","+g+",\""+FP+"\","+e+"]";
        return "{\"nonce\":\""+NONCE+"\",\"message\":\""+encode(utf8(msg))+"\",\"expiresAt\":"+e+"}";
    }
    private static String grantBody(long expiry){return "{\"credential\":\""+CREDENTIAL+"\",\"expiresAt\":"+expiry+"}";}
    private static String gatewayChallenge(long g,String role,String credential,String fp,long issued,long expiry){
        String digest=hash(g==0?"[\"enroll\",0,\""+FP+"\",null,[]]":"[\"status\","+g+",null,null,[]]");
        String msg="[\"family-tracker-synthetic-gateway-v1\",\""+INSTANCE+"\",\""+GNONCE+"\","+issued+","+expiry+",\""+role+"\",\""+hash(credential)+"\",\""+digest+"\",\""+fp+"\"]";
        return "{\"nonce\":\""+GNONCE+"\",\"message\":\""+encode(utf8(msg))+"\",\"expiresAt\":"+expiry+"}";
    }
    private static String permit(){
        byte[] body=utf8("[\"family-tracker-independent-enrollment-v1\",\""+SCOPE+"\",\""+hash("permit")+"\",\"lab-alice\",\""+FP+"\",\"enroll\",0,"+NOW+","+(NOW+120_000)+"]");
        return encode(body)+"."+encode(sign(ADMIN,body));
    }
    private static String hash(String s){return hash(utf8(s));}
    private static String hash(byte[] b){try{return encode(MessageDigest.getInstance("SHA-256").digest(b));}catch(GeneralSecurityException e){throw new AssertionError(e);}}
    private static String encode(byte[] b){return Base64.getUrlEncoder().withoutPadding().encodeToString(b);}
    private static byte[] utf8(String s){return s.getBytes(StandardCharsets.UTF_8);}
    private static KeyPair ec(){try{var g=KeyPairGenerator.getInstance("EC");g.initialize(new ECGenParameterSpec("secp256r1"));return g.generateKeyPair();}catch(GeneralSecurityException e){throw new AssertionError(e);}}
    private static byte[] sign(KeyPair pair,byte[] body){try{var sig=Signature.getInstance("SHA256withECDSA");sig.initSign(pair.getPrivate());sig.update(body);return sig.sign();}catch(GeneralSecurityException e){throw new AssertionError(e);}}
    private static void await(CountDownLatch l){try{check(l.await(5,TimeUnit.SECONDS));}catch(InterruptedException e){Thread.currentThread().interrupt();throw new AssertionError(e);}}
    private static void denied(Runnable action){try{action.run();throw new AssertionError("expected denial");}catch(RuntimeException e){
        Throwable x=e instanceof CompletionException?e.getCause():e;check(x instanceof IllegalStateException&&"Connected identity unavailable".equals(x.getMessage()));
    }}
    private static void check(boolean b){if(!b)throw new AssertionError("connected identity check failed");}
}
