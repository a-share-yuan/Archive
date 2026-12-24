package com.fssc.archive.trust;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.cert.CertPath;
import java.security.cert.CertPathValidator;
import java.security.cert.CertificateFactory;
import java.security.cert.PKIXParameters;
import java.security.cert.TrustAnchor;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.springframework.stereotype.Service;

import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Service
@RequiredArgsConstructor
@Slf4j
public class TrustStoreService {

    static {
        if (java.security.Security.getProvider("BC") == null) {
            java.security.Security.addProvider(new BouncyCastleProvider());
        }
    }

    private final ArchiveTrustProperties properties;
    private Set<X509Certificate> trustedCertificates = Set.of();

    @PostConstruct
    public synchronized void reload() {
        trustedCertificates = Set.of();
        String configured = properties.getTrustedCaCert();
        if (configured == null || configured.isBlank()) {
            return;
        }
        try {
            Path path = Path.of(configured);
            List<Path> files = new ArrayList<>();
            if (Files.isRegularFile(path)) {
                files.add(path);
            } else if (Files.isDirectory(path)) {
                try (Stream<Path> stream = Files.list(path)) {
                    stream.filter(Files::isRegularFile)
                            .filter(item -> {
                                String name = item.getFileName().toString().toLowerCase();
                                return name.endsWith(".cer") || name.endsWith(".crt") || name.endsWith(".pem");
                            })
                            .forEach(files::add);
                }
            } else {
                log.warn("可信 CA 证书路径不存在，电子验签将保持 WARN");
                return;
            }
            Set<X509Certificate> loaded = new HashSet<>();
            CertificateFactory factory = CertificateFactory.getInstance("X.509", "BC");
            for (Path file : files) {
                try (InputStream input = Files.newInputStream(file)) {
                    factory.generateCertificates(input).forEach(cert -> loaded.add((X509Certificate) cert));
                }
            }
            trustedCertificates = Set.copyOf(loaded);
            log.info("已加载可信 CA 证书 {} 张", trustedCertificates.size());
        } catch (Exception ex) {
            log.warn("可信 CA 证书加载失败，电子验签将保持 WARN: {}", ex.getMessage());
        }
    }

    public Set<X509Certificate> trustedCertificates() {
        return trustedCertificates;
    }

    public boolean isTrusted(X509Certificate certificate) {
        return trustedCertificates.contains(certificate);
    }

    public X509Certificate validateSigner(X509Certificate signer, Collection<X509Certificate> supplied)
            throws GeneralSecurityException {
        signer.checkValidity();
        if (isTrusted(signer)) {
            return signer;
        }
        if (trustedCertificates.isEmpty()) {
            throw new GeneralSecurityException("未配置可信 CA 证书");
        }
        List<X509Certificate> chain = new ArrayList<>();
        chain.add(signer);
        Set<X509Certificate> seen = new HashSet<>();
        seen.add(signer);
        X509Certificate current = signer;
        while (!isTrusted(current)) {
            X509Certificate issuer = findIssuer(current, supplied);
            if (issuer == null) {
                throw new GeneralSecurityException("签名证书链未连接到可信 CA");
            }
            if (!seen.add(issuer)) {
                throw new GeneralSecurityException("签名证书链存在循环");
            }
            current.verify(issuer.getPublicKey(), "BC");
            if (!isTrusted(issuer)) {
                if (issuer.getBasicConstraints() < 0) {
                    throw new GeneralSecurityException("签发者不是 CA 证书");
                }
                chain.add(issuer);
            }
            current = issuer;
        }
        CertificateFactory factory = CertificateFactory.getInstance("X.509", "BC");
        CertPath path = factory.generateCertPath(chain);
        PKIXParameters parameters = new PKIXParameters(toTrustAnchors());
        parameters.setRevocationEnabled(false);
        CertPathValidator.getInstance("PKIX", "BC").validate(path, parameters);
        return signer;
    }

    private X509Certificate findIssuer(X509Certificate certificate, Collection<X509Certificate> supplied) {
        for (X509Certificate candidate : trustedCertificates) {
            if (certificate.getIssuerX500Principal().equals(candidate.getSubjectX500Principal())) {
                return candidate;
            }
        }
        for (X509Certificate candidate : supplied) {
            if (certificate.getIssuerX500Principal().equals(candidate.getSubjectX500Principal())) {
                return candidate;
            }
        }
        return null;
    }

    private Set<TrustAnchor> toTrustAnchors() {
        Set<TrustAnchor> anchors = new HashSet<>();
        for (X509Certificate certificate : trustedCertificates) {
            anchors.add(new TrustAnchor(certificate, null));
        }
        return anchors;
    }
}
