package family.tracker.core;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.Base64;
import java.util.concurrent.*;

/** Test-only disposable JVM client; fixed loopback HTTP, never part of Android APKs. */
public final class ConnectedIdentityInterop {
    private static final long NOW=1_700_000_000_000L;
    private static final int LIMIT=8192;
    private static ConnectedIdentitySession.Reply post(int port,ConnectedIdentitySession.Request request) {
        HttpURLConnection connection=null;
        try{
            URL url=new URL("http://127.0.0.1:"+port+request.route().path());
            connection=(HttpURLConnection)url.openConnection(Proxy.NO_PROXY);
            connection.setInstanceFollowRedirects(false);connection.setConnectTimeout(3000);connection.setReadTimeout(3000);
            connection.setRequestMethod("POST");connection.setDoOutput(true);connection.setUseCaches(false);
            connection.setRequestProperty("Content-Type","application/json");
            if(request.bearer()!=null)connection.setRequestProperty("Authorization","Bearer "+request.bearer());
            byte[] bytes=request.body().getBytes(StandardCharsets.UTF_8);
            check(bytes.length<=LIMIT);connection.setFixedLengthStreamingMode(bytes.length);
            try(OutputStream out=connection.getOutputStream()){out.write(bytes);}
            int status=connection.getResponseCode();
            // Never read bodies from errors or follow redirects.
            if(status!=200)return new ConnectedIdentitySession.Reply(status,"application/json","");
            check(connection.getContentLengthLong()<=LIMIT);
            byte[] body;
            try(InputStream in=connection.getInputStream()){body=in.readNBytes(LIMIT+1);}
            check(body.length<=LIMIT);
            return new ConnectedIdentitySession.Reply(status,connection.getContentType(),new String(body,StandardCharsets.UTF_8));
        }catch(IOException|RuntimeException e){throw new IllegalStateException("Fixture transport unavailable");}
        finally{if(connection!=null)connection.disconnect();}
    }
    public static void main(String[] args){
        String stage="setup";
        ExecutorService transport=Executors.newSingleThreadExecutor();
        try{
            // The private fixture key is disposable and passed on stdin, never
            // on the command line or to an APK. Actual Android uses Keystore.
            var in=new BufferedReader(new InputStreamReader(System.in,StandardCharsets.UTF_8));
            String mode=in.readLine();int port=Integer.parseInt(in.readLine());check(port>0&&port<=65535);
            String scope=in.readLine(),admin=in.readLine(),device=in.readLine(),pkcs8=in.readLine(),pinOrPermit=in.readLine();
            check(in.readLine()==null);
            PrivateKey key=KeyFactory.getInstance("EC").generatePrivate(new PKCS8EncodedKeySpec(Base64.getUrlDecoder().decode(pkcs8)));
            IdentityPresentation.Signer signer=bytes->{
                var signature=Signature.getInstance("SHA256withECDSA");signature.initSign(key);signature.update(bytes);return signature.sign();
            };
            ConnectedIdentitySession.Transport wire=request->CompletableFuture.supplyAsync(()->post(port,request),transport);
            ConnectedIdentitySession.Clock clock=()->new ConnectedIdentitySession.Time(NOW,1000L);
            var role=IdentityPresentation.Role.ALICE;
            boolean renewal="renew".equals(mode),denial="denied".equals(mode);
            check(renewal||denial||"enroll".equals(mode));
            var session=renewal?ConnectedIdentitySession.renew(role,1,pinOrPermit,device,signer,clock,wire)
                    :ConnectedIdentitySession.enroll(role,scope,admin,device,signer,clock,wire);
            stage="identity-begin";
            String nonce=session.begin().toCompletableFuture().get(5,TimeUnit.SECONDS);
            stage="identity-exchange";
            // Trusted test server independently checks exactly this nonce-bound
            // fictional compact token; not a real JWT or Google authentication.
            var exchange=session.complete("fictional."+nonce+".fixture",renewal?null:pinOrPermit);
            if(denial){
                try{exchange.toCompletableFuture().get(5,TimeUnit.SECONDS);throw new AssertionError("denial expected");}
                catch(ExecutionException e){check(session.stage()==ConnectedIdentitySession.Stage.CLOSED);}
            }else{
                check(exchange.toCompletableFuture().get(5,TimeUnit.SECONDS)==ConnectedIdentitySession.Stage.GRANT_READY);
                stage="signed-registry-operation";
                var result=session.checkRegistry().toCompletableFuture().get(5,TimeUnit.SECONDS);
                check(result==(renewal?ConnectedIdentitySession.Stage.RENEWAL_STATUS_VERIFIED:ConnectedIdentitySession.Stage.ENROLLMENT_COMMIT_UNVERIFIED));
            }
            check(!session.sharingEnabled());session.cancel();
            System.out.println("connected_identity_loopback=PASS "+mode);
        }catch(Exception|AssertionError e){
            System.err.println("connected_identity_loopback=FAIL stage="+stage+" ("+e.getClass().getSimpleName()+")");
            System.exit(1);
        }finally{transport.shutdownNow();}
    }
    private static void check(boolean b){if(!b)throw new IllegalStateException("Fixture check failed");}
}
