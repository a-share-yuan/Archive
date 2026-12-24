package com.fssc.archive.trust;

import java.io.ByteArrayInputStream;
import java.security.GeneralSecurityException;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.interactive.digitalsignature.PDSignature;
import org.apache.pdfbox.pdmodel.interactive.form.PDAcroForm;
import org.apache.pdfbox.pdmodel.interactive.form.PDField;
import org.apache.pdfbox.pdmodel.interactive.form.PDSignatureField;
import org.bouncycastle.asn1.ASN1Encoding;
import org.bouncycastle.asn1.ASN1InputStream;
import org.bouncycastle.asn1.cms.ContentInfo;
import org.bouncycastle.cms.CMSProcessableByteArray;
import org.bouncycastle.cms.CMSSignedData;
import org.bouncycastle.cms.SignerInformation;
import org.bouncycastle.cms.SignerInformationStore;
import org.bouncycastle.cms.SignerInformationVerifier;
import org.bouncycastle.cms.jcajce.JcaSimpleSignerInfoVerifierBuilder;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.springframework.stereotype.Component;

@Component
public class PdfSignatureVerifier {

    private static final String PROVIDER = "BC";

    public SignatureCheck verify(byte[] pdf, TrustStoreService trustStore) {
        try (PDDocument document = Loader.loadPDF(pdf)) {
            PDAcroForm form = document.getDocumentCatalog().getAcroForm();
            if (form == null) {
                return new SignatureCheck(SignatureCheck.UNSIGNED, "PDF 无签名字段");
            }
            List<PDSignature> signatures = new ArrayList<>();
            for (PDField field : form.getFieldTree()) {
                if (field instanceof PDSignatureField signatureField && signatureField.getSignature() != null) {
                    signatures.add(signatureField.getSignature());
                }
            }
            if (signatures.isEmpty()) {
                return new SignatureCheck(SignatureCheck.UNSIGNED, "PDF 无电子签名");
            }
            List<String> notes = new ArrayList<>();
            boolean untrusted = false;
            for (PDSignature signature : signatures) {
                String subFilter = signature.getSubFilter();
                if (!"adbe.pkcs7.detached".equalsIgnoreCase(subFilter)
                        && !"ETSI.CAdES.detached".equalsIgnoreCase(subFilter)) {
                    return new SignatureCheck(SignatureCheck.UNSUPPORTED,
                            "不支持的 PDF 签名类型：" + subFilter);
                }
                SignatureCheck check = verifySignature(signature, pdf, trustStore);
                notes.add(check.message());
                untrusted |= SignatureCheck.WARN.equals(check.status());
            }
            return new SignatureCheck(untrusted ? SignatureCheck.WARN : SignatureCheck.PASS,
                    String.join("；", notes));
        } catch (SignatureException ex) {
            return new SignatureCheck(SignatureCheck.FAIL, ex.getMessage());
        } catch (Exception ex) {
            return new SignatureCheck(SignatureCheck.FAIL, "PDF 验签失败：" + concise(ex));
        }
    }

    private SignatureCheck verifySignature(PDSignature signature, byte[] pdf, TrustStoreService trustStore)
            throws Exception {
        int[] range = signature.getByteRange();
        if (range == null || range.length != 4 || range[0] != 0
                || range[1] < 0 || range[2] < range[1]
                || (long) range[2] + range[3] > pdf.length) {
            throw new SignatureException("PDF 签名 ByteRange 无效（" + Arrays.toString(range)
                    + "，文件长度 " + pdf.length + "），文件可能被篡改");
        }
        byte[] signedContent = new byte[range[1] + range[3]];
        System.arraycopy(pdf, range[0], signedContent, 0, range[1]);
        System.arraycopy(pdf, range[2], signedContent, range[1], range[3]);
        byte[] cmsBytes = trimPadding(signature.getContents());
        CMSSignedData signedData = new CMSSignedData(new CMSProcessableByteArray(signedContent), cmsBytes);
        SignerInformationStore signerStore = signedData.getSignerInfos();
        if (signerStore.size() == 0) {
            throw new SignatureException("PDF 签名不包含签名者信息");
        }
        List<String> signers = new ArrayList<>();
        boolean untrusted = false;
        for (SignerInformation signer : signerStore.getSigners()) {
            Collection<org.bouncycastle.cert.X509CertificateHolder> holders =
                    signedData.getCertificates().getMatches(signer.getSID());
            if (holders.isEmpty()) {
                throw new SignatureException("PDF 签名缺少证书");
            }
            SignerInformationVerifier verifier = new JcaSimpleSignerInfoVerifierBuilder()
                    .setProvider(PROVIDER)
                    .build(holders.iterator().next());
            if (!signer.verify(verifier)) {
                throw new SignatureException("PDF 内容签名校验失败，文件可能被篡改");
            }
            JcaX509CertificateConverter converter = new JcaX509CertificateConverter().setProvider(PROVIDER);
            X509Certificate signerCertificate = converter.getCertificate(holders.iterator().next());
            List<X509Certificate> chain = signedData.getCertificates().getMatches(null).stream().map(holder -> {
                try {
                    return converter.getCertificate(holder);
                } catch (Exception ex) {
                    throw new IllegalStateException(ex);
                }
            }).toList();
            try {
                trustStore.validateSigner(signerCertificate, chain);
            } catch (GeneralSecurityException ex) {
                untrusted = true;
                signers.add("密码学签名有效但证书链未通过可信验证：" + concise(ex));
                continue;
            }
            signers.add(signerCertificate.getSubjectX500Principal().getName());
        }
        return new SignatureCheck(untrusted ? SignatureCheck.WARN : SignatureCheck.PASS,
                "PDF 签名验证" + (untrusted ? "存在未受信证书链" : "通过") + "（"
                        + String.join("、", signers) + "）");
    }

    private static byte[] trimPadding(byte[] value) throws Exception {
        if (value == null || value.length == 0) {
            throw new SignatureException("PDF 签名内容为空");
        }
        try (ASN1InputStream input = new ASN1InputStream(new ByteArrayInputStream(value))) {
            return ContentInfo.getInstance(input.readObject()).getEncoded(ASN1Encoding.DER);
        }
    }

    private static String concise(Exception ex) {
        String message = ex.getMessage();
        return message == null || message.length() > 300 ? ex.getClass().getSimpleName() : message;
    }

    private static final class SignatureException extends GeneralSecurityException {
        SignatureException(String message) {
            super(message);
        }
    }
}
