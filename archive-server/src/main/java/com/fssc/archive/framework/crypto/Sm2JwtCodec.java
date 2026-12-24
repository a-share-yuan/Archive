package com.fssc.archive.framework.crypto;

import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Security;
import java.security.interfaces.ECPrivateKey;
import java.security.interfaces.ECPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.Map;

import org.bouncycastle.asn1.pkcs.PrivateKeyInfo;
import org.bouncycastle.asn1.x509.SubjectPublicKeyInfo;
import org.bouncycastle.crypto.CryptoException;
import org.bouncycastle.crypto.params.ECDomainParameters;
import org.bouncycastle.crypto.params.ECPrivateKeyParameters;
import org.bouncycastle.crypto.params.ECPublicKeyParameters;
import org.bouncycastle.crypto.signers.SM2Signer;
import org.bouncycastle.jce.ECNamedCurveTable;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.bouncycastle.jce.spec.ECNamedCurveParameterSpec;
import org.bouncycastle.jcajce.provider.asymmetric.util.EC5Util;
import org.bouncycastle.openssl.PEMKeyPair;
import org.bouncycastle.openssl.PEMParser;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class Sm2JwtCodec {

    private static final String CURVE = "sm2p256v1";
    private static final ECNamedCurveParameterSpec SM2_SPEC = ECNamedCurveTable.getParameterSpec(CURVE);
    private static final ECDomainParameters SM2_DOMAIN = new ECDomainParameters(
            SM2_SPEC.getCurve(), SM2_SPEC.getG(), SM2_SPEC.getN(), SM2_SPEC.getH());
    private static final Base64.Encoder URL_ENCODER = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder URL_DECODER = Base64.getUrlDecoder();

    static {
        if (Security.getProvider(BouncyCastleProvider.PROVIDER_NAME) == null) {
            Security.addProvider(new BouncyCastleProvider());
        }
    }

    private final String privateKeyPem;
    private final String publicKeyPem;
    private final PrivateKey privateKey;
    private final PublicKey publicKey;

    public Sm2JwtCodec(@Value("${archive.jwt.sm2-private-key:}") String privateKeyPem,
                       @Value("${archive.jwt.sm2-public-key:}") String publicKeyPem) {
        this.privateKeyPem = normalize(privateKeyPem);
        this.publicKeyPem = normalize(publicKeyPem);
        this.privateKey = this.privateKeyPem.isEmpty() ? null : parsePrivateKey(this.privateKeyPem);
        this.publicKey = this.publicKeyPem.isEmpty() ? null : parsePublicKey(this.publicKeyPem);
        if (privateKey != null) {
            requireSm2Curve(((ECPrivateKey) privateKey).getParams());
        }
        if (publicKey != null) {
            requireSm2Curve(((ECPublicKey) publicKey).getParams());
        }
    }

    public void validate() {
        if (privateKey == null || publicKey == null) {
            throw new IllegalStateException("dual/sm 模式要求同时配置 ARCHIVE_JWT_SM2_PRIVATE_KEY 与 ARCHIVE_JWT_SM2_PUBLIC_KEY");
        }
        String probe = "archive-sm2-keypair-check";
        if (!verify(probe, sign(probe))) {
            throw new IllegalStateException("ARCHIVE_JWT_SM2_PUBLIC_KEY 与 SM2 私钥不匹配");
        }
    }

    public String sign(String input) {
        if (privateKey == null) {
            throw new IllegalStateException("SM2 私钥未配置");
        }
        try {
            SM2Signer signer = new SM2Signer();
            signer.init(true, new ECPrivateKeyParameters(((ECPrivateKey) privateKey).getS(), SM2_DOMAIN));
            byte[] data = input.getBytes(StandardCharsets.US_ASCII);
            signer.update(data, 0, data.length);
            return URL_ENCODER.encodeToString(signer.generateSignature());
        } catch (CryptoException | RuntimeException ex) {
            throw new IllegalStateException("SM2 签名失败", ex);
        }
    }

    public boolean verify(String input, String signature) {
        if (publicKey == null || signature == null || signature.isBlank()) {
            return false;
        }
        try {
            byte[] encoded = URL_DECODER.decode(signature);
            SM2Signer verifier = new SM2Signer();
            ECPublicKey ecPublic = (ECPublicKey) publicKey;
            verifier.init(false, new ECPublicKeyParameters(
                    EC5Util.convertPoint(ecPublic.getParams(), ecPublic.getW()), SM2_DOMAIN));
            byte[] data = input.getBytes(StandardCharsets.US_ASCII);
            verifier.update(data, 0, data.length);
            return verifier.verifySignature(encoded);
        } catch (RuntimeException ex) {
            return false;
        }
    }

    public static String encodeJson(Map<String, Object> value, com.fasterxml.jackson.databind.ObjectMapper mapper) {
        try {
            return URL_ENCODER.encodeToString(mapper.writeValueAsBytes(value));
        } catch (com.fasterxml.jackson.core.JsonProcessingException ex) {
            throw new IllegalStateException("JWT JSON 序列化失败", ex);
        }
    }

    private static PrivateKey parsePrivateKey(String pem) {
        try (PEMParser reader = new PEMParser(new StringReader(pem))) {
            Object value = reader.readObject();
            PrivateKeyInfo info;
            if (value instanceof PEMKeyPair pair) {
                info = pair.getPrivateKeyInfo();
            } else if (value instanceof PrivateKeyInfo keyInfo) {
                info = keyInfo;
            } else {
                throw new IllegalStateException("ARCHIVE_JWT_SM2_PRIVATE_KEY 必须是未加密的 PKCS#8 或 SEC1 EC 私钥");
            }
            return KeyFactory.getInstance("EC", BouncyCastleProvider.PROVIDER_NAME)
                    .generatePrivate(new PKCS8EncodedKeySpec(info.getEncoded()));
        } catch (IOException | GeneralSecurityException ex) {
            throw new IllegalStateException("SM2 私钥解析失败", ex);
        }
    }

    private static PublicKey parsePublicKey(String pem) {
        try (PEMParser reader = new PEMParser(new StringReader(pem))) {
            Object value = reader.readObject();
            SubjectPublicKeyInfo info;
            if (value instanceof SubjectPublicKeyInfo publicInfo) {
                info = publicInfo;
            } else {
                throw new IllegalStateException("ARCHIVE_JWT_SM2_PUBLIC_KEY 必须是 X.509 SubjectPublicKeyInfo 公钥");
            }
            return KeyFactory.getInstance("EC", BouncyCastleProvider.PROVIDER_NAME)
                    .generatePublic(new X509EncodedKeySpec(info.getEncoded()));
        } catch (IOException | GeneralSecurityException ex) {
            throw new IllegalStateException("SM2 公钥解析失败", ex);
        }
    }

    private static void requireSm2Curve(java.security.spec.ECParameterSpec spec) {
        org.bouncycastle.jce.spec.ECParameterSpec actual = EC5Util.convertSpec(spec);
        if (!SM2_SPEC.getCurve().equals(actual.getCurve())
                || !SM2_SPEC.getG().equals(actual.getG())
                || !SM2_SPEC.getN().equals(actual.getN())) {
            throw new IllegalStateException("SM2 JWT 密钥必须使用 sm2p256v1 曲线");
        }
    }

    private static String normalize(String value) {
        if (value == null) {
            return "";
        }
        String normalized = value.replace("\\n", "\n").trim();
        return normalized;
    }
}
