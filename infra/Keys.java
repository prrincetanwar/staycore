import java.nio.file.*;
import java.security.*;
class Keys {
    public static void main(String[] args) throws Exception {
        var privateFile=Path.of("/keys/private.der");
        var publicFile=Path.of("/keys/public.der");
        if(Files.exists(privateFile)&&Files.exists(publicFile))return;
        var generator=KeyPairGenerator.getInstance("RSA");
        generator.initialize(3072);
        var pair=generator.generateKeyPair();
        Files.write(privateFile,pair.getPrivate().getEncoded());
        Files.write(publicFile,pair.getPublic().getEncoded());
        Files.setAttribute(privateFile,"unix:uid",10001);
        Files.setPosixFilePermissions(privateFile,java.nio.file.attribute.PosixFilePermissions.fromString("r--------"));
    }
}
