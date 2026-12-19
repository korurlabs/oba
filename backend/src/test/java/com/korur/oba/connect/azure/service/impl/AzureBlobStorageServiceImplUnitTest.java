package com.korur.oba.connect.azure.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.InputStreamSource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.io.ByteArrayInputStream;
import java.io.InputStream;

// 4. Internal
import com.korur.oba.connect.azure.client.AzureBlobStorageMultiContainerClient;
import com.korur.oba.dojo.logging.service.LoggingService;

class AzureBlobStorageServiceImplUnitTest {

    private final AzureBlobStorageMultiContainerClient blobStorageClient =
            mock(AzureBlobStorageMultiContainerClient.class);
    private final AzureBlobStorageServiceImpl service =
            new AzureBlobStorageServiceImpl(blobStorageClient, mock(LoggingService.class));

    @Nested
    class UploadFileFromSource {

        @Test
        @DisplayName("A file is handed to storage as a stream with its size and the blob address is returned")
        void source_isStreamedWithItsSize() {
            // Arrange
            InputStream content = new ByteArrayInputStream(new byte[] {1, 2, 3});
            InputStreamSource source = () -> content;
            when(blobStorageClient.uploadFile(eq("file.docx"), any(InputStream.class), eq(3L)))
                    .thenReturn("https://blob/file.docx");

            // Act
            String url = service.uploadFile("file.docx", source, 3L);

            // Assert
            assertThat(url).isEqualTo("https://blob/file.docx");
        }

        @Test
        @DisplayName("The upload runs outside a transaction, so no database connection is held during the transfer")
        void upload_runsOutsideAnyTransaction() throws NoSuchMethodException {
            // Arrange and act
            Transactional upload = AzureBlobStorageServiceImpl.class
                    .getMethod("uploadFile", String.class, InputStreamSource.class, long.class)
                    .getAnnotation(Transactional.class);

            // Assert
            assertThat(upload.propagation()).isEqualTo(Propagation.NOT_SUPPORTED);
        }
    }
}
