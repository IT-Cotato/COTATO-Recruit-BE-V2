package com.cotato.recruit.domain.auth.jwt;

import java.io.IOException;
import java.nio.file.Files;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import org.springframework.security.converter.RsaKeyConverters;
import org.springframework.util.Assert;

record JwtKeyPair(RSAPublicKey publicKey, RSAPrivateKey privateKey) {

    JwtKeyPair {
        Assert.isTrue(publicKey.getModulus().bitLength() >= 2048, "JWT requires RSA keys of at least 2048 bits");
        Assert.isTrue(publicKey.getModulus().equals(privateKey.getModulus())
                && privateKey instanceof RSAPrivateCrtKey crt
                && publicKey.getPublicExponent().equals(crt.getPublicExponent()), "JWT key pair does not match");
    }

    static JwtKeyPair load(JwtProperties.Token settings) {
        try (var publicFile = Files.newInputStream(settings.publicKeyPath());
                var privateFile = Files.newInputStream(settings.privateKeyPath())) {
            return new JwtKeyPair(RsaKeyConverters.x509().convert(publicFile),
                    RsaKeyConverters.pkcs8().convert(privateFile));
        } catch (IOException | IllegalArgumentException ex) {
            throw new IllegalStateException("Check JWT PEM files for " + settings.audience());
        }
    }
}
