package com.supportplatform.push;

import com.zerodeplibs.webpush.VAPIDKeyPair;
import com.zerodeplibs.webpush.VAPIDKeyPairs;
import com.zerodeplibs.webpush.key.PrivateKeySources;
import com.zerodeplibs.webpush.key.PublicKeySources;

import java.math.BigInteger;
import java.security.AlgorithmParameters;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.Signature;
import java.security.interfaces.ECPrivateKey;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.ECParameterSpec;
import java.security.spec.ECPoint;
import java.security.spec.ECPrivateKeySpec;
import java.security.spec.ECPublicKeySpec;
import java.util.Arrays;
import java.util.Base64;

/**
 * The key pair that proves a push comes from us, read from the usual
 * URL-safe base64 form (65-byte public point, 32-byte private number).
 */
record VapidKeys(String publicKey, VAPIDKeyPair pair) {

    /** @throws IllegalArgumentException if either key is malformed or they are not a pair. Never quotes a key. */
    static VapidKeys parse(String publicKey, String privateKey) {
        try {
            byte[] point = decode(publicKey);
            byte[] scalar = decode(privateKey);
            if (point.length != 65 || point[0] != 4 || scalar.length != 32) {
                throw new IllegalArgumentException("wrong length or format");
            }
            AlgorithmParameters parameters = AlgorithmParameters.getInstance("EC");
            parameters.init(new ECGenParameterSpec("secp256r1"));
            ECParameterSpec curve = parameters.getParameterSpec(ECParameterSpec.class);
            KeyFactory factory = KeyFactory.getInstance("EC");
            ECPrivateKey priv = (ECPrivateKey) factory.generatePrivate(new ECPrivateKeySpec(new BigInteger(1, scalar), curve));
            ECPublicKey pub = (ECPublicKey) factory.generatePublic(new ECPublicKeySpec(new ECPoint(
                    new BigInteger(1, Arrays.copyOfRange(point, 1, 33)),
                    new BigInteger(1, Arrays.copyOfRange(point, 33, 65))), curve));
            requirePair(priv, pub);
            return new VapidKeys(Base64.getUrlEncoder().withoutPadding().encodeToString(point),
                    VAPIDKeyPairs.of(PrivateKeySources.ofECPrivateKey(priv), PublicKeySources.ofECPublicKey(pub)));
        } catch (GeneralSecurityException e) {
            // The cause can describe the key, so it is left out.
            throw new IllegalArgumentException("not valid P-256 keys");
        }
    }

    private static void requirePair(ECPrivateKey priv, ECPublicKey pub) throws GeneralSecurityException {
        byte[] probe = {1, 2, 3};
        Signature signer = Signature.getInstance("SHA256withECDSA");
        signer.initSign(priv);
        signer.update(probe);
        byte[] signature = signer.sign();
        signer.initVerify(pub);
        signer.update(probe);
        if (!signer.verify(signature)) {
            throw new IllegalArgumentException("the public and private keys do not belong together");
        }
    }

    private static byte[] decode(String value) {
        try {
            return Base64.getUrlDecoder().decode(value.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("not URL-safe base64");
        }
    }

    /** Keeps the private key out of any log line that prints this record. */
    @Override
    public String toString() {
        return "VapidKeys[" + publicKey + "]";
    }
}
