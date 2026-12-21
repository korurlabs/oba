package com.korur.oba.connect.apple.mdm.helper;

// 1. Framework-level

// 2. Third-party
import com.dd.plist.NSArray;
import com.dd.plist.NSDictionary;
import com.dd.plist.NSNumber;
import com.dd.plist.NSObject;
import com.dd.plist.XMLPropertyListParser;
import org.bouncycastle.cert.X509CertificateHolder;
import org.bouncycastle.cms.CMSSignedData;
import org.bouncycastle.cms.SignerInformation;
import org.bouncycastle.cms.jcajce.JcaSimpleSignerInfoVerifierBuilder;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 3. Java SDK
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.Provider;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.entity.AppleConnection;
import com.korur.oba.connect.apple.fixture.AppleCredentialTestData;
import com.korur.oba.connect.apple.fixture.AppleCredentialTestData.Credential;
import com.korur.oba.connect.apple.helper.AppleCredentialHelper;
import com.korur.oba.connect.apple.mdm.validator.EnrollmentProfileValidator;
import com.korur.oba.connect.apple.properties.ApplePlatformSettings;
import com.korur.oba.connect.apple.validator.AppleCredentialValidator;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.service.AESEncryptionService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EnrollmentProfileBuilderUnitTest {

    private static final Provider BOUNCY_CASTLE = new BouncyCastleProvider();
    private static final Instant EXPIRY = Instant.now().plus(365, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS);
    private static final Credential PROFILE_SIGNER = AppleCredentialTestData.rsa("Ulak Profile Signing", EXPIRY);
    private static final Credential OTHER_SIGNER = AppleCredentialTestData.rsa("Other Signing", EXPIRY);
    private static final URI ORIGIN = URI.create("https://devices.example.test");
    private static final String TOPIC = "com.apple.mgmt.External.example-topic";
    private static final String CLIENT_IDENTIFIER = "client-identifier-of-the-enrollment";
    private static final String ENCRYPTED_SIGNER_KEY = "encrypted-profile-signer-key";

    @Mock
    private AESEncryptionService aesEncryptionService;

    @Mock
    private LoggingService loggingService;

    private UUID connectionId;
    private UUID organizationId;

    @BeforeEach
    void setUp() {
        connectionId = UUID.randomUUID();
        organizationId = UUID.randomUUID();
    }

    private EnrollmentProfileBuilder aBuilderWithTheOrigin(URI origin) {
        ApplePlatformSettings settings = new ApplePlatformSettings(null, null, origin);
        AppleCredentialHelper credentialHelper =
                new AppleCredentialHelper(new AppleCredentialValidator(loggingService), loggingService);
        return new EnrollmentProfileBuilder(settings,
                new ConfigurationProfileSigner(credentialHelper, aesEncryptionService, loggingService),
                new EnrollmentProfileValidator(settings, loggingService), loggingService);
    }

    private AppleConnection aConnectionWithTheTopic(String apnsTopic) {
        AppleConnection connection = AppleConnection.builder()
                .profileSigningCertificate(PROFILE_SIGNER.certificatePem())
                .profileSigningKeyEncrypted(ENCRYPTED_SIGNER_KEY)
                .apnsTopic(apnsTopic)
                .organizationId(organizationId)
                .build();
        connection.setId(connectionId);
        return connection;
    }

    private static NSDictionary aProfileReadFrom(byte[] signedProfile) throws Exception {
        CMSSignedData signedData = new CMSSignedData(signedProfile);
        byte[] profile = (byte[]) signedData.getSignedContent().getContent();
        return (NSDictionary) XMLPropertyListParser.parse(profile);
    }

    private static NSDictionary aPayloadOfType(NSDictionary profile, String payloadType) {
        NSArray payloads = (NSArray) profile.objectForKey("PayloadContent");
        for (NSObject payload : payloads.getArray()) {
            NSDictionary dictionary = (NSDictionary) payload;
            if (payloadType.equals(dictionary.objectForKey("PayloadType").toJavaObject())) {
                return dictionary;
            }
        }
        throw new AssertionError("No payload of type " + payloadType);
    }

    private static Object aValue(NSDictionary payload, String key) {
        return payload.objectForKey(key).toJavaObject();
    }

    @Nested
    @DisplayName("Building the signed enrollment profile")
    class BuildSignedProfile {

        @Test
        @DisplayName("The profile is a CMS SignedData that verifies against the connection's profile signer")
        void signedProfile_verifiesAgainstTheProfileSigner() throws Exception {
            // Arrange: a connection whose stored signer key decrypts to the signer's PEM.
            when(aesEncryptionService.decrypt(ENCRYPTED_SIGNER_KEY)).thenReturn(PROFILE_SIGNER.pkcs8KeyPem());

            // Act: the profile is built for an enrollment request.
            byte[] signedProfile = aBuilderWithTheOrigin(ORIGIN)
                    .buildSignedProfile(aConnectionWithTheTopic(TOPIC), CLIENT_IDENTIFIER);

            // Assert: exactly one signer, carrying the signer certificate, and the signature verifies with it.
            CMSSignedData signedData = new CMSSignedData(signedProfile);
            Collection<SignerInformation> signers = signedData.getSignerInfos().getSigners();
            assertThat(signers).hasSize(1);
            SignerInformation signer = signers.iterator().next();
            assertThat(signer.verify(new JcaSimpleSignerInfoVerifierBuilder().setProvider(BOUNCY_CASTLE)
                    .build(PROFILE_SIGNER.certificate()))).isTrue();
            Collection<X509CertificateHolder> included = signedData.getCertificates().getMatches(signer.getSID());
            assertThat(included).hasSize(1);
            assertThat(included.iterator().next().getEncoded()).isEqualTo(PROFILE_SIGNER.certificate().getEncoded());
        }

        @Test
        @DisplayName("The signature does not verify against another key's certificate")
        void signedProfile_doesNotVerifyAgainstAnotherCertificate() throws Exception {
            // Arrange: a connection whose stored signer key decrypts to the signer's PEM.
            when(aesEncryptionService.decrypt(ENCRYPTED_SIGNER_KEY)).thenReturn(PROFILE_SIGNER.pkcs8KeyPem());

            // Act: the profile is built for an enrollment request.
            byte[] signedProfile = aBuilderWithTheOrigin(ORIGIN)
                    .buildSignedProfile(aConnectionWithTheTopic(TOPIC), CLIENT_IDENTIFIER);

            // Assert: another certificate does not verify the signature.
            SignerInformation signer = new CMSSignedData(signedProfile).getSignerInfos().getSigners().iterator().next();
            assertThat(signer.verify(new JcaSimpleSignerInfoVerifierBuilder().setProvider(BOUNCY_CASTLE)
                    .build(OTHER_SIGNER.certificate()))).isFalse();
        }

        @Test
        @DisplayName("The profile is a system Configuration that disallows manual removal, holding the identity and MDM payloads")
        void profile_isASystemConfigurationThatDisallowsManualRemoval() throws Exception {
            // Arrange: a connection whose stored signer key decrypts to the signer's PEM.
            when(aesEncryptionService.decrypt(ENCRYPTED_SIGNER_KEY)).thenReturn(PROFILE_SIGNER.pkcs8KeyPem());

            // Act: the profile is built and read back.
            NSDictionary profile = aProfileReadFrom(aBuilderWithTheOrigin(ORIGIN)
                    .buildSignedProfile(aConnectionWithTheTopic(TOPIC), CLIENT_IDENTIFIER));

            // Assert: the outer profile and its two payloads.
            assertThat(aValue(profile, "PayloadType")).isEqualTo("Configuration");
            assertThat(aValue(profile, "PayloadIdentifier")).isEqualTo("com.korur.ulak.enrollment");
            assertThat(aValue(profile, "PayloadScope")).isEqualTo("System");
            assertThat(aValue(profile, "PayloadRemovalDisallowed")).isEqualTo(true);
            assertThat(((NSArray) profile.objectForKey("PayloadContent")).count()).isEqualTo(2);
            UUID.fromString((String) aValue(profile, "PayloadUUID"));
        }

        @Test
        @DisplayName("The ACME payload asks for an attested P-384 Secure Enclave key from the connection's directory")
        void acmePayload_asksForAnAttestedHardwareBoundKey() throws Exception {
            // Arrange: a connection whose stored signer key decrypts to the signer's PEM.
            when(aesEncryptionService.decrypt(ENCRYPTED_SIGNER_KEY)).thenReturn(PROFILE_SIGNER.pkcs8KeyPem());

            // Act: the profile is built and its ACME payload read back.
            NSDictionary acme = aPayloadOfType(aProfileReadFrom(aBuilderWithTheOrigin(ORIGIN)
                    .buildSignedProfile(aConnectionWithTheTopic(TOPIC), CLIENT_IDENTIFIER)), "com.apple.security.acme");

            // Assert: directory, client identifier and key requirements.
            assertThat(aValue(acme, "DirectoryURL"))
                    .isEqualTo("https://devices.example.test/ulak/acme/" + connectionId + "/directory");
            assertThat(aValue(acme, "ClientIdentifier")).isEqualTo(CLIENT_IDENTIFIER);
            assertThat(((NSNumber) acme.objectForKey("KeySize")).intValue()).isEqualTo(384);
            assertThat(aValue(acme, "KeyType")).isEqualTo("ECSECPrimeRandom");
            assertThat(aValue(acme, "HardwareBound")).isEqualTo(true);
            assertThat(aValue(acme, "Attest")).isEqualTo(true);
            NSArray subject = (NSArray) acme.objectForKey("Subject");
            NSArray commonName = (NSArray) ((NSArray) subject.objectAtIndex(0)).objectAtIndex(0);
            assertThat(commonName.objectAtIndex(0).toJavaObject()).isEqualTo("CN");
        }

        @Test
        @DisplayName("The MDM payload uses the connection's URLs and topic, the ACME identity, signed messages and every right")
        void mdmPayload_usesTheConnectionAndTheAcmeIdentity() throws Exception {
            // Arrange: a connection whose stored signer key decrypts to the signer's PEM.
            when(aesEncryptionService.decrypt(ENCRYPTED_SIGNER_KEY)).thenReturn(PROFILE_SIGNER.pkcs8KeyPem());

            // Act: the profile is built and both payloads read back.
            NSDictionary profile = aProfileReadFrom(aBuilderWithTheOrigin(ORIGIN)
                    .buildSignedProfile(aConnectionWithTheTopic(TOPIC), CLIENT_IDENTIFIER));
            NSDictionary acme = aPayloadOfType(profile, "com.apple.security.acme");
            NSDictionary mdm = aPayloadOfType(profile, "com.apple.mdm");

            // Assert: URLs, topic, identity reference and the channel settings.
            assertThat(aValue(mdm, "ServerURL"))
                    .isEqualTo("https://devices.example.test/ulak/mdm/" + connectionId + "/connect");
            assertThat(aValue(mdm, "CheckInURL"))
                    .isEqualTo("https://devices.example.test/ulak/mdm/" + connectionId + "/checkin");
            assertThat(aValue(mdm, "Topic")).isEqualTo(TOPIC);
            assertThat(aValue(mdm, "IdentityCertificateUUID")).isEqualTo(aValue(acme, "PayloadUUID"));
            assertThat(aValue(mdm, "SignMessage")).isEqualTo(true);
            assertThat(((NSNumber) mdm.objectForKey("AccessRights")).intValue()).isEqualTo(8191);
            assertThat(aValue(mdm, "CheckOutWhenRemoved")).isEqualTo(true);
            assertThat(((NSArray) mdm.objectForKey("ServerCapabilities")).objectAtIndex(0).toJavaObject())
                    .isEqualTo("com.apple.mdm.bootstraptoken");
        }

        @Test
        @DisplayName("No trusted root is installed and the organization id appears nowhere in the profile")
        void profile_installsNoRootAndNamesNoOrganization() throws Exception {
            // Arrange: a connection whose stored signer key decrypts to the signer's PEM.
            when(aesEncryptionService.decrypt(ENCRYPTED_SIGNER_KEY)).thenReturn(PROFILE_SIGNER.pkcs8KeyPem());

            // Act: the profile is built and its plist text read back.
            byte[] signedProfile = aBuilderWithTheOrigin(ORIGIN)
                    .buildSignedProfile(aConnectionWithTheTopic(TOPIC), CLIENT_IDENTIFIER);
            byte[] profile = (byte[]) new CMSSignedData(signedProfile).getSignedContent().getContent();
            String profileText = new String(profile, StandardCharsets.UTF_8);

            // Assert: only the two payload types, every URL under the connection, no organization id.
            NSDictionary parsed = (NSDictionary) XMLPropertyListParser.parse(profile);
            List<Object> payloadTypes = new ArrayList<>();
            for (NSObject payload : ((NSArray) parsed.objectForKey("PayloadContent")).getArray()) {
                payloadTypes.add(((NSDictionary) payload).objectForKey("PayloadType").toJavaObject());
            }
            assertThat(payloadTypes).containsExactly("com.apple.security.acme", "com.apple.mdm");
            assertThat(profileText).doesNotContain(organizationId.toString());
            assertThat(profileText.split("https://", -1)).hasSize(4);
            assertThat(profileText.split(ORIGIN + "/ulak/(acme|mdm)/" + connectionId + "/", -1)).hasSize(4);
        }

        @Test
        @DisplayName("Without the public device origin no profile is built and no key is decrypted")
        void noOrigin_isRefusedBeforeAnyKeyIsDecrypted() {
            // Arrange: the platform has no public device origin.
            EnrollmentProfileBuilder builder = aBuilderWithTheOrigin(null);

            // Act and Assert: the request is refused with the state code.
            assertThatThrownBy(() -> builder.buildSignedProfile(aConnectionWithTheTopic(TOPIC), CLIENT_IDENTIFIER))
                    .isInstanceOf(ConflictException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "APL_STA_006");
            verifyNoInteractions(aesEncryptionService);
        }

        @Test
        @DisplayName("A connection without a push topic gets no profile and no key is decrypted")
        void noTopic_isRefusedBeforeAnyKeyIsDecrypted() {
            // Arrange: the connection has no push certificate yet.
            AppleConnection connection = aConnectionWithTheTopic(null);

            // Act and Assert: the request is refused with the state code.
            assertThatThrownBy(() -> aBuilderWithTheOrigin(ORIGIN).buildSignedProfile(connection, CLIENT_IDENTIFIER))
                    .isInstanceOf(ConflictException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "APL_STA_007");
            verifyNoInteractions(aesEncryptionService);
        }
    }
}
