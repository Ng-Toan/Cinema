package com.ngtoan.cinema;
import org.springframework.test.context.DynamicPropertyRegistry;
import java.nio.file.*;
import java.security.*;
import java.util.Base64;
final class AuthTestKeys {
    private static final Path PRIVATE,PUBLIC;
    static {
        try {
            var generator=KeyPairGenerator.getInstance("RSA");generator.initialize(2048);var pair=generator.generateKeyPair();
            PRIVATE=Files.createTempFile("cinema-test-private-",".pem");PUBLIC=Files.createTempFile("cinema-test-public-",".pem");
            Files.writeString(PRIVATE,pem("PRIVATE KEY",pair.getPrivate().getEncoded()));Files.writeString(PUBLIC,pem("PUBLIC KEY",pair.getPublic().getEncoded()));
            PRIVATE.toFile().deleteOnExit();PUBLIC.toFile().deleteOnExit();
        }catch(Exception e){throw new ExceptionInInitializerError(e);}
    }
    private static String pem(String type,byte[] bytes){return "-----BEGIN "+type+"-----\n"+Base64.getMimeEncoder(64,new byte[]{10}).encodeToString(bytes)+"\n-----END "+type+"-----\n";}
    static void configure(DynamicPropertyRegistry registry){registry.add("cinema.google.enabled",()->"false");registry.add("cinema.auth.cookie-secure",()->"true");registry.add("cinema.auth.local-http",()->"false");registry.add("cinema.auth.cookie-same-site",()->"Strict");registry.add("cinema.auth.issuer",()->"cinema");registry.add("cinema.auth.audience",()->"cinema-web");registry.add("cinema.auth.private-key",()->PRIVATE.toString());registry.add("cinema.auth.public-key",()->PUBLIC.toString());}
}
