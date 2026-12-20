package com.korur.oba.connect.apple.fixture;

// 2. Third-party
import org.bouncycastle.asn1.ASN1EncodableVector;
import org.bouncycastle.asn1.ASN1Integer;
import org.bouncycastle.asn1.ASN1Sequence;
import org.bouncycastle.asn1.DERSequence;
import org.bouncycastle.asn1.DERSet;
import org.bouncycastle.asn1.cms.CMSObjectIdentifiers;
import org.bouncycastle.asn1.cms.ContentInfo;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.asn1.x509.Extension;
import org.bouncycastle.asn1.x509.KeyUsage;
import org.bouncycastle.cert.X509v3CertificateBuilder;
import org.bouncycastle.cert.jcajce.JcaCertStore;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.cms.CMSProcessableByteArray;
import org.bouncycastle.cms.CMSSignedData;
import org.bouncycastle.cms.CMSSignedDataGenerator;
import org.bouncycastle.cms.jcajce.JcaSignerInfoGeneratorBuilder;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;
import org.bouncycastle.operator.jcajce.JcaDigestCalculatorProviderBuilder;

// 3. Java SDK
import java.math.BigInteger;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.Provider;
import java.security.cert.X509Certificate;
import java.security.spec.ECGenParameterSpec;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Date;
import java.util.HexFormat;
import java.util.List;

/**
 * Device identities and Mdm-Signature headers generated per test run: a device CA of a connection, a Mac
 * identity it issues, and a detached CMS signature over a body as macOS sends it. No test holds a real
 * credential.
 */
public final class UlakMdmSignatureTestData {

    private UlakMdmSignatureTestData() {
        throw new UnsupportedOperationException("Test data class should not be instantiated");
    }

    private static final Provider BOUNCY_CASTLE = new BouncyCastleProvider();
    private static final String SIGNATURE_ALGORITHM = "SHA256withECDSA";

    public static AppleCredentialTestData.Credential deviceCa() {
        return AppleCredentialTestData.ecP384("Ulak Device CA", Instant.now().plus(3650, ChronoUnit.DAYS));
    }

    /** A Mac identity of the CA, valid one year, with digitalSignature as ACME issuance writes it. */
    public static AppleCredentialTestData.Credential identity(AppleCredentialTestData.Credential ca) {
        return issue(ca, KeyUsage.digitalSignature, Instant.now().plus(365, ChronoUnit.DAYS));
    }

    public static AppleCredentialTestData.Credential identityWithoutSigning(AppleCredentialTestData.Credential ca) {
        return issue(ca, KeyUsage.keyEncipherment, Instant.now().plus(365, ChronoUnit.DAYS));
    }

    public static AppleCredentialTestData.Credential expiredIdentity(AppleCredentialTestData.Credential ca) {
        return issue(ca, KeyUsage.digitalSignature, Instant.now().minus(1, ChronoUnit.HOURS));
    }

    /** The Mdm-Signature header: base64 of a detached CMS signature of the identity over the body. */
    public static String sign(AppleCredentialTestData.Credential identity, byte[] body) {
        List<AppleCredentialTestData.Credential> signers = new ArrayList<>();
        signers.add(identity);
        return signDetached(signers, List.of(identity.certificate()), body, SIGNATURE_ALGORITHM);
    }

    /** The Mdm-Signature header signed with the given JCA algorithm, such as SHA1withECDSA. */
    public static String signWithAlgorithm(AppleCredentialTestData.Credential identity, byte[] body,
                                           String algorithm) {
        return signDetached(List.of(identity), List.of(identity.certificate()), body, algorithm);
    }

    /** A signature whose SignerInfos SET holds an INTEGER instead of a SignerInfo. */
    public static String signWithMalformedSigners(AppleCredentialTestData.Credential identity, byte[] body) {
        try {
            byte[] valid = Base64.getDecoder().decode(sign(identity, body));
            ASN1Sequence signedData = ASN1Sequence.getInstance(ContentInfo.getInstance(valid).getContent());
            ASN1EncodableVector malformed = new ASN1EncodableVector();
            // Keep every field of the SignedData but the last, the SignerInfos SET, which gets an INTEGER.
            for (int index = 0; index < signedData.size() - 1; index++) {
                malformed.add(signedData.getObjectAt(index));
            }
            malformed.add(new DERSet(new ASN1Integer(1)));
            ContentInfo contentInfo = new ContentInfo(CMSObjectIdentifiers.signedData, new DERSequence(malformed));
            return Base64.getEncoder().encodeToString(contentInfo.getEncoded());
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }

    /** Signed by both identities, each with its own SignerInfo. */
    public static String signTwice(AppleCredentialTestData.Credential first, AppleCredentialTestData.Credential second,
                                   byte[] body) {
        return signDetached(List.of(first, second), List.of(first.certificate(), second.certificate()), body,
                SIGNATURE_ALGORITHM);
    }

    /** Signed by the identity while the bag holds only another certificate, which the SID does not name. */
    public static String signWithOtherBag(X509Certificate bagCertificate,
                                          AppleCredentialTestData.Credential signer, byte[] body) {
        return signDetached(List.of(signer), List.of(bagCertificate), body, SIGNATURE_ALGORITHM);
    }

    public static String fingerprint(X509Certificate certificate) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(certificate.getEncoded()));
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static String signDetached(List<AppleCredentialTestData.Credential> signers,
                                       List<X509Certificate> bag, byte[] body, String algorithm) {
        try {
            CMSSignedDataGenerator generator = new CMSSignedDataGenerator();
            for (AppleCredentialTestData.Credential signer : signers) {
                generator.addSignerInfoGenerator(new JcaSignerInfoGeneratorBuilder(
                        new JcaDigestCalculatorProviderBuilder().setProvider(BOUNCY_CASTLE).build())
                        .build(new JcaContentSignerBuilder(algorithm).setProvider(BOUNCY_CASTLE)
                                .build(signer.keyPair().getPrivate()), signer.certificate()));
            }
            generator.addCertificates(new JcaCertStore(bag));
            CMSSignedData signed = generator.generate(new CMSProcessableByteArray(body), false);
            return Base64.getEncoder().encodeToString(signed.getEncoded());
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static AppleCredentialTestData.Credential issue(AppleCredentialTestData.Credential ca, int keyUsage,
                                                            Instant notAfter) {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("EC", BOUNCY_CASTLE);
            generator.initialize(new ECGenParameterSpec("secp256r1"));
            KeyPair keyPair = generator.generateKeyPair();
            Instant notBefore = Instant.now().minus(1, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS);
            X509v3CertificateBuilder builder = new JcaX509v3CertificateBuilder(
                    X500Name.getInstance(ca.certificate().getSubjectX500Principal().getEncoded()),
                    BigInteger.valueOf(System.nanoTime()), Date.from(notBefore), Date.from(notAfter),
                    new X500Name("CN=C02TESTSERIAL"), keyPair.getPublic());
            builder.addExtension(Extension.keyUsage, true, new KeyUsage(keyUsage));
            X509Certificate certificate = new JcaX509CertificateConverter().setProvider(BOUNCY_CASTLE)
                    .getCertificate(builder.build(new JcaContentSignerBuilder("SHA384withECDSA")
                            .setProvider(BOUNCY_CASTLE).build(ca.keyPair().getPrivate())));
            return new AppleCredentialTestData.Credential(keyPair, certificate);
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }
}
