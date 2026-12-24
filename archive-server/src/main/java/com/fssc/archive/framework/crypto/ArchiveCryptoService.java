package com.fssc.archive.framework.crypto;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.Security;
import java.util.HexFormat;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.bouncycastle.crypto.digests.SM3Digest;
import org.bouncycastle.crypto.macs.HMac;
import org.bouncycastle.crypto.params.KeyParameter;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class ArchiveCryptoService {

    public static final String LEGACY = "legacy";
    public static final String DUAL = "dual";
    public static final String SM = "sm";
    public static final String SHA256 = "SHA256";
    public static final String SM3 = "SM3";

    static {
        if (Security.getProvider(BouncyCastleProvider.PROVIDER_NAME) == null) {
            Security.addProvider(new BouncyCastleProvider());
        }
    }

    private final String mode;

    public ArchiveCryptoService(@Value("${archive.crypto.mode:legacy}") String mode) {
        String normalized = mode == null ? LEGACY : mode.trim().toLowerCase();
        if (!LEGACY.equals(normalized) && !DUAL.equals(normalized) && !SM.equals(normalized)) {
            throw new IllegalArgumentException("archive.crypto.mode 仅支持 legacy、dual 或 sm");
        }
        this.mode = normalized;
    }

    public String mode() {
        return mode;
    }

    public boolean writesSm3() {
        return DUAL.equals(mode) || SM.equals(mode);
    }

    public boolean acceptsLegacy() {
        return LEGACY.equals(mode) || DUAL.equals(mode);
    }

    public boolean acceptsSm3() {
        return DUAL.equals(mode) || SM.equals(mode);
    }

    public String digestHex(String algorithm, byte[] input) {
        return switch (algorithm) {
            case "MD5" -> legacyDigest("MD5", input);
            case SHA256 -> legacyDigest(SHA256, input);
            case SM3 -> HexFormat.of().formatHex(sm3(input));
            default -> throw new IllegalArgumentException("不支持的摘要算法: " + algorithm);
        };
    }

    public String currentBodyDigestHex(String body) {
        return digestHex(writesSm3() ? SM3 : SHA256, bytes(body));
    }

    public String currentHmacHex(String secret, String data) {
        return hmacHex(writesSm3() ? SM3 : SHA256, secret, data);
    }

    public String currentSignaturePrefix() {
        return writesSm3() ? "sm3=" : "sha256=";
    }

    public String hmacHex(String algorithm, String secret, String data) {
        return switch (algorithm) {
            case SHA256 -> legacyHmacHex(secret, data);
            case SM3 -> HexFormat.of().formatHex(sm3Hmac(secret, data));
            default -> throw new IllegalArgumentException("不支持的 HMAC 算法: " + algorithm);
        };
    }

    public boolean verifyHmac(String secret, String data, String signature) {
        if (signature == null || signature.isBlank()) {
            return false;
        }
        String value = signature.trim();
        if (value.startsWith("sm3=")) {
            return acceptsSm3() && constantEquals(hmacHex(SM3, secret, data), value.substring(4));
        }
        if (value.startsWith("sha256=")) {
            return acceptsLegacy() && constantEquals(hmacHex(SHA256, secret, data), value.substring(7));
        }
        if (acceptsLegacy() && constantEquals(hmacHex(SHA256, secret, data), value)) {
            return true;
        }
        return acceptsSm3() && constantEquals(hmacHex(SM3, secret, data), value);
    }

    public boolean verifyHmac(String algorithm, String secret, String data, String signature) {
        if (signature == null) {
            return false;
        }
        String value = signature.trim();
        if (value.startsWith("sm3=")) {
            value = value.substring(4);
        } else if (value.startsWith("sha256=")) {
            value = value.substring(7);
        }
        boolean accepted = SM3.equals(algorithm) ? acceptsSm3() : SHA256.equals(algorithm) && acceptsLegacy();
        return accepted && constantEquals(hmacHex(algorithm, secret, data), value);
    }

    private static String legacyDigest(String algorithm, byte[] input) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance(algorithm).digest(input));
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException(algorithm + " 不可用", ex);
        }
    }

    private static String legacyHmacHex(String secret, String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(bytes(secret), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(bytes(data)));
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("HMAC-SHA256 不可用", ex);
        }
    }

    private static byte[] sm3(byte[] input) {
        SM3Digest digest = new SM3Digest();
        digest.update(input, 0, input.length);
        byte[] output = new byte[digest.getDigestSize()];
        digest.doFinal(output, 0);
        return output;
    }

    private static byte[] sm3Hmac(String secret, String data) {
        HMac mac = new HMac(new SM3Digest());
        mac.init(new KeyParameter(bytes(secret)));
        byte[] input = bytes(data);
        mac.update(input, 0, input.length);
        byte[] output = new byte[mac.getMacSize()];
        mac.doFinal(output, 0);
        return output;
    }

    private static boolean constantEquals(String expected, String provided) {
        return MessageDigest.isEqual(bytes(expected), bytes(provided));
    }

    private static byte[] bytes(String value) {
        return (value == null ? "" : value).getBytes(StandardCharsets.UTF_8);
    }
}
