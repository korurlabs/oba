package com.korur.oba.connect.apple.helper;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

// 2. Third-party
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.asn1.x500.X500NameBuilder;
import org.bouncycastle.asn1.x500.style.BCStyle;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.bouncycastle.openssl.jcajce.JcaPEMWriter;
import org.bouncycastle.openssl.jcajce.JcaPKCS8Generator;
import org.bouncycastle.operator.ContentSigner;
import org.bouncycastle.operator.OperatorCreationException;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;
import org.bouncycastle.pkcs.PKCS10CertificationRequest;
import org.bouncycastle.pkcs.jcajce.JcaPKCS10CertificationRequestBuilder;

// 3. Java SDK
import java.io.IOException;
import java.io.InputStream;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Provider;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

// 4. Internal
import com.korur.oba.connect.apple.constant.AppleConstant;
import com.korur.oba.connect.apple.constant.ApnsConstant;
import com.korur.oba.connect.apple.constant.helper.ApnsCsrSignerLogConstant;
import com.korur.oba.connect.apple.enums.AppleCredentialSource;
import com.korur.oba.connect.apple.exception.ExceptionDomainAppleError;
import com.korur.oba.connect.apple.properties.ApplePlatformSettings;
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Creates the push certificate request an admin uploads at identity.apple.com: a new RSA 2048 push key, its
 * PKCS#10 CSR, and the CSR signed with Korur's MDM vendor key in the format Apple's portal reads.
 *
 * Bigger picture:
 * Apple issues an MDM push certificate only for a CSR an MDM vendor vouches for. The request is an XML
 * plist with PushCertRequestCSR (base64 of the CSR DER), PushCertCertificateChain (the vendor certificate,
 * the Apple intermediate that issued it and Apple's root, as concatenated PEM) and PushCertSignature
 * (base64 of the SHA-256 RSA signature of the CSR DER by the vendor key); the file is the base64 of that
 * plist. Apple's public intermediates and roots ship with the application, and the chain is built from
 * the ones that really issued the vendor certificate, so a vendor certificate from another Apple
 * intermediate is refused here and never reaches Apple. The vendor key signs nothing else and is never
 * logged. Bouncy Castle is used as a provider instance of its own and never registered with the JCA.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Component
public class ApnsCsrSigner {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ApnsCsrSigner.class);
    private static final Provider BOUNCY_CASTLE = new BouncyCastleProvider();
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final ApplePlatformSettings applePlatformSettings;
    private final AppleCredentialHelper appleCredentialHelper;
    private final LoggingService loggingService;
    private final List<X509Certificate> appleCaCertificates;

    /**
     * Purpose:
     * Creates the signer with Apple's intermediates and roots bundled with the application.
     *
     * @param applePlatformSettings the platform values, holding the vendor certificate and key
     * @param appleCredentialHelper reads the generated push key back before it is stored
     * @param loggingService        the logger
     * @throws IllegalStateException when a bundled Apple certificate cannot be read, which stops startup
     */
    @Autowired
    public ApnsCsrSigner(ApplePlatformSettings applePlatformSettings, AppleCredentialHelper appleCredentialHelper,
                         LoggingService loggingService) {
        this(applePlatformSettings, appleCredentialHelper, loggingService, readBundledAppleCertificates());
    }

    /**
     * Purpose:
     * Creates the signer with the given Apple certificates, so tests can stand in a CA of their own.
     *
     * @param applePlatformSettings the platform values, holding the vendor certificate and key
     * @param appleCredentialHelper reads the generated push key back before it is stored
     * @param loggingService        the logger
     * @param appleCaCertificates   the intermediates and roots a vendor certificate may chain to
     */
    ApnsCsrSigner(ApplePlatformSettings applePlatformSettings, AppleCredentialHelper appleCredentialHelper,
                  LoggingService loggingService, List<X509Certificate> appleCaCertificates) {
        this.applePlatformSettings = applePlatformSettings;
        this.appleCredentialHelper = appleCredentialHelper;
        this.loggingService = loggingService;
        this.appleCaCertificates = List.copyOf(appleCaCertificates);
    }

    /**
     * Purpose:
     * Generates a new push key pair and returns its key with the vendor-signed request for its CSR.
     *
     * Bigger picture:
     * The caller checks first that the vendor pair is configured. The key is returned as plain PKCS#8 PEM
     * for the caller to encrypt at once; it is never logged.
     *
     * @param organizationName the organization's name, written into the CSR's subject
     * @return the push key and the request to upload at Apple
     * @throws InternalServerErrorException {@link ExceptionDomainAppleError#INT_APPLE_APNS_REQUEST_FAILED}
     *                                      when the key, the CSR or the signature cannot be made, or no
     *                                      bundled Apple certificate issued the vendor certificate
     */
    public SignedApnsRequest createSignedRequest(String organizationName) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, ApnsCsrSignerLogConstant.CREATING_REQUEST);
        // The vendor certificate Apple issued to Korur as an MDM vendor.
        X509Certificate vendorCertificate = applePlatformSettings.getMdmVendorCertificate();
        // Find the Apple intermediate that issued the vendor certificate.
        X509Certificate intermediate = findIssuer(vendorCertificate);
        // Find the Apple root that issued that intermediate.
        X509Certificate root = findIssuer(intermediate);
        // Refuse a vendor certificate whose chain does not end at an Apple root, so Apple never receives it.
        ensureVendorChainComplete(vendorCertificate, intermediate, root);
        List<X509Certificate> vendorChain = List.of(vendorCertificate, intermediate, root);
        try {
            // A new push key for every request, so a renewal never reuses the working key.
            KeyPairGenerator keyPairGenerator = KeyPairGenerator.getInstance(ApnsConstant.KEY_ALGORITHM,
                    BOUNCY_CASTLE);
            keyPairGenerator.initialize(ApnsConstant.KEY_SIZE, SECURE_RANDOM);
            KeyPair keyPair = keyPairGenerator.generateKeyPair();
            // The CSR names the organization, so the admin can tell whose request it is in Apple's portal.
            X500Name subject = new X500NameBuilder(BCStyle.INSTANCE)
                    .addRDN(BCStyle.O, organizationName)
                    .addRDN(BCStyle.CN, ApnsConstant.CSR_COMMON_NAME)
                    .build();
            ContentSigner csrSigner = new JcaContentSignerBuilder(AppleConstant.SIGNATURE_ALGORITHM_RSA)
                    .setProvider(BOUNCY_CASTLE)
                    .setSecureRandom(SECURE_RANDOM)
                    .build(keyPair.getPrivate());
            PKCS10CertificationRequest csr = new JcaPKCS10CertificationRequestBuilder(subject, keyPair.getPublic())
                    .build(csrSigner);
            byte[] csrDer = csr.getEncoded();
            // The vendor key vouches for exactly these CSR bytes.
            Signature vendorSigner = Signature.getInstance(AppleConstant.SIGNATURE_ALGORITHM_RSA, BOUNCY_CASTLE);
            vendorSigner.initSign(applePlatformSettings.getMdmVendorKey(), SECURE_RANDOM);
            vendorSigner.update(csrDer);
            byte[] signature = vendorSigner.sign();
            // Build the plist and encode it as the file Apple's portal takes.
            String plist = buildPlist(csrDer, vendorChain, signature);
            String request = Base64.getEncoder().encodeToString(plist.getBytes(StandardCharsets.UTF_8));
            // The key leaves as PKCS#8 PEM, the form every stored key of the connection has.
            String privateKeyPem = writePem(new JcaPKCS8Generator(keyPair.getPrivate(), null));
            // Read the key back as it is read at the certificate upload, so a key that would fail is never stored.
            appleCredentialHelper.readPrivateKey(AppleCredentialSource.STORED,
                    ApnsConstant.PENDING_PRIVATE_KEY_LABEL, privateKeyPem);
            loggingService.observe(LOG_PREFIX, LogLayer.HELPER, ApnsCsrSignerLogConstant.REQUEST_CREATED,
                    vendorChain.size());
            return new SignedApnsRequest(privateKeyPem, request);
        } catch (GeneralSecurityException | OperatorCreationException | IOException exception) {
            // The exception names an algorithm or encoding fault and never a key, so it is logged in full.
            loggingService.error(LOG_PREFIX, LogLayer.HELPER, ApnsCsrSignerLogConstant.REQUEST_FAILED, exception);
            throw new InternalServerErrorException(ExceptionDomainAppleError.INT_APPLE_APNS_REQUEST_FAILED);
        }
    }

    private X509Certificate findIssuer(X509Certificate certificate) {
        // A certificate whose own issuer was not found has no issuer to look for.
        if (certificate == null) {
            return null;
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, ApnsCsrSignerLogConstant.FINDING_ISSUER,
                certificate.getIssuerX500Principal().getName());
        // Each link is proven by its signature, not only by its name, so Apple's portal never receives a
        // chain it would refuse.
        for (X509Certificate candidate : appleCaCertificates) {
            if (candidate.getSubjectX500Principal().equals(certificate.getIssuerX500Principal())) {
                try {
                    certificate.verify(candidate.getPublicKey(), BOUNCY_CASTLE);
                    loggingService.observe(LOG_PREFIX, LogLayer.HELPER, ApnsCsrSignerLogConstant.ISSUER_FOUND,
                            candidate.getSubjectX500Principal().getName());
                    return candidate;
                } catch (GeneralSecurityException | RuntimeException exception) {
                    // rule-10-no-op -- reason: a failed verification rules this candidate out; when no
                    // candidate is left the chain check logs the missing chain at ERROR and refuses the request.
                }
            }
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, ApnsCsrSignerLogConstant.ISSUER_NOT_FOUND,
                certificate.getIssuerX500Principal().getName());
        return null;
    }

    private void ensureVendorChainComplete(X509Certificate vendorCertificate, X509Certificate intermediate,
                                           X509Certificate root) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, ApnsCsrSignerLogConstant.CHECKING_VENDOR_CHAIN);
        // The intermediate must not be a root itself, and the root must be self-issued.
        boolean intermediateIsIntermediate = intermediate != null
                && !intermediate.getSubjectX500Principal().equals(intermediate.getIssuerX500Principal());
        boolean rootIsRoot = root != null
                && root.getSubjectX500Principal().equals(root.getIssuerX500Principal());
        if (!intermediateIsIntermediate || !rootIsRoot) {
            loggingService.error(LOG_PREFIX, LogLayer.HELPER, ApnsCsrSignerLogConstant.VENDOR_CHAIN_NOT_FOUND,
                    vendorCertificate.getIssuerX500Principal().getName());
            throw new InternalServerErrorException(ExceptionDomainAppleError.INT_APPLE_APNS_REQUEST_FAILED);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, ApnsCsrSignerLogConstant.VENDOR_CHAIN_CHECKED);
    }

    private static String buildPlist(byte[] csrDer, List<X509Certificate> vendorChain, byte[] signature)
            throws IOException {
        // The chain is the certificates' PEM blocks one after another, vendor first.
        StringWriter chainPem = new StringWriter();
        try (JcaPEMWriter pemWriter = new JcaPEMWriter(chainPem)) {
            for (X509Certificate certificate : vendorChain) {
                pemWriter.writeObject(certificate);
            }
        }
        // Base64 and PEM text hold no character XML would need escaped, so the values go in as they are.
        StringBuilder plist = new StringBuilder(ApnsConstant.PLIST_HEADER);
        plist.append(String.format(ApnsConstant.PLIST_ENTRY, ApnsConstant.PLIST_KEY_CERTIFICATE_CHAIN, chainPem));
        plist.append(String.format(ApnsConstant.PLIST_ENTRY, ApnsConstant.PLIST_KEY_CSR,
                Base64.getEncoder().encodeToString(csrDer)));
        plist.append(String.format(ApnsConstant.PLIST_ENTRY, ApnsConstant.PLIST_KEY_SIGNATURE,
                Base64.getEncoder().encodeToString(signature)));
        plist.append(ApnsConstant.PLIST_FOOTER);
        return plist.toString();
    }

    private static String writePem(Object value) throws IOException {
        StringWriter text = new StringWriter();
        try (JcaPEMWriter pemWriter = new JcaPEMWriter(text)) {
            pemWriter.writeObject(value);
        }
        return text.toString();
    }

    private static List<X509Certificate> readBundledAppleCertificates() {
        List<X509Certificate> certificates = new ArrayList<>();
        for (String resource : ApnsConstant.APPLE_CA_RESOURCES) {
            try (InputStream input = new ClassPathResource(resource).getInputStream()) {
                CertificateFactory factory = CertificateFactory.getInstance(ApnsConstant.CERTIFICATE_TYPE);
                certificates.add((X509Certificate) factory.generateCertificate(input));
            } catch (IOException | GeneralSecurityException exception) {
                // These public certificates ship inside the application, so a missing one is a broken build.
                throw new IllegalStateException(String.format(ApnsConstant.APPLE_CA_UNREADABLE, resource),
                        exception);
            }
        }
        return certificates;
    }

    /**
     * Purpose:
     * A new push key and the vendor-signed request for its CSR.
     *
     * Bigger picture:
     * It never leaves the service that stores the key encrypted. Its text form names nothing, so a log
     * line or an exception that prints it can never print the key.
     *
     * @param privateKeyPem the plain push key as PKCS#8 PEM
     * @param request       the base64 of the plist to upload at identity.apple.com
     */
    public record SignedApnsRequest(String privateKeyPem, String request) {

        @Override
        public String toString() {
            return "SignedApnsRequest[]";
        }
    }
}
