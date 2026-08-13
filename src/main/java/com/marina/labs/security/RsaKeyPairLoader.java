package com.marina.labs.security;

import org.bouncycastle.asn1.pkcs.PrivateKeyInfo;
import org.bouncycastle.asn1.x509.SubjectPublicKeyInfo;
import org.bouncycastle.openssl.PEMKeyPair;
import org.bouncycastle.openssl.PEMParser;
import org.bouncycastle.openssl.jcajce.JcaPEMKeyConverter;
import org.bouncycastle.openssl.jcajce.JcaPEMWriter;

import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.security.PrivateKey;
import java.security.PublicKey;

public class RsaKeyPairLoader {

    public static KeyPair loadOrGenerate(String keysDirectory, String privateKeyFileName, String publicKeyFileName) throws Exception {
        Path keysPath = Paths.get(keysDirectory);
        File privateKeyFile = keysPath.resolve(privateKeyFileName).toFile();
        File publicKeyFile = keysPath.resolve(publicKeyFileName).toFile();

        if (privateKeyFile.exists() && publicKeyFile.exists()) {
            return loadKeysFromFiles(privateKeyFile, publicKeyFile);
        }

        KeyPair keyPair = generateKeyPair();
        saveKeysToFiles(keyPair, keysPath, privateKeyFile, publicKeyFile);
        return keyPair;
    }

    private static KeyPair generateKeyPair() throws NoSuchAlgorithmException {
        KeyPairGenerator keyPairGenerator = KeyPairGenerator.getInstance("RSA");
        keyPairGenerator.initialize(2048);
        return keyPairGenerator.generateKeyPair();
    }

    private static void saveKeysToFiles(KeyPair keyPair, Path keysPath, File privateKeyFile, File publicKeyFile) throws Exception {
        if (!Files.exists(keysPath)) {
            Files.createDirectories(keysPath);
        }

        try (JcaPEMWriter pemWriter = new JcaPEMWriter(new FileWriter(privateKeyFile))) {
            pemWriter.writeObject(keyPair.getPrivate());
        }

        try (JcaPEMWriter pemWriter = new JcaPEMWriter(new FileWriter(publicKeyFile))) {
            pemWriter.writeObject(keyPair.getPublic());
        }
    }

    private static KeyPair loadKeysFromFiles(File privateKeyFile, File publicKeyFile) throws Exception {
        JcaPEMKeyConverter converter = new JcaPEMKeyConverter();

        PrivateKey privateKey;
        try (PEMParser pemParser = new PEMParser(new FileReader(privateKeyFile))) {
            Object object = pemParser.readObject();
            if (object instanceof PEMKeyPair) {
                privateKey = converter.getPrivateKey(((PEMKeyPair) object).getPrivateKeyInfo());
            } else if (object instanceof PrivateKeyInfo) {
                privateKey = converter.getPrivateKey((PrivateKeyInfo) object);
            } else {
                throw new IllegalArgumentException("Unsupported private key format");
            }
        }

        PublicKey publicKey;
        try (PEMParser pemParser = new PEMParser(new FileReader(publicKeyFile))) {
            Object object = pemParser.readObject();
            if (object instanceof SubjectPublicKeyInfo) {
                publicKey = converter.getPublicKey((SubjectPublicKeyInfo) object);
            } else if (object instanceof PEMKeyPair) {
                publicKey = converter.getPublicKey(((PEMKeyPair) object).getPublicKeyInfo());
            } else {
                throw new IllegalArgumentException("Unsupported public key format");
            }
        }

        return new KeyPair(publicKey, privateKey);
    }
}
