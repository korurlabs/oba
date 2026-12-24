package com.korur.oba.apps.mail.integration;

// 1. Framework-level
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.util.StreamUtils;

// 3. Java SDK
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;

/** An answer whose body was read into memory, so that it can be recorded and then read again by the client. */
final class KeptResponse implements ClientHttpResponse {

    private final ClientHttpResponse response;
    private final byte[] body;

    KeptResponse(ClientHttpResponse response) throws IOException {
        this.response = response;
        this.body = StreamUtils.copyToByteArray(response.getBody());
    }

    @Override
    public HttpStatusCode getStatusCode() throws IOException {
        return response.getStatusCode();
    }

    @Override
    public String getStatusText() throws IOException {
        return response.getStatusText();
    }

    @Override
    public HttpHeaders getHeaders() {
        return response.getHeaders();
    }

    @Override
    public InputStream getBody() {
        return new ByteArrayInputStream(body);
    }

    @Override
    public void close() {
        response.close();
    }
}
