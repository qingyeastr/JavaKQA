package com.qingyun.intelligentqa.llm;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.ConnectException;
import java.net.SocketTimeoutException;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.ResourceAccessException;

class ChatModelClientTests {

    @Test
    void shouldDistinguishTimeoutFromOtherNetworkErrors() {
        assertTrue(ChatModelClient.isTimeout(
                new ResourceAccessException("read", new SocketTimeoutException("read timed out"))));
        assertFalse(ChatModelClient.isTimeout(
                new ResourceAccessException("refused", new ConnectException("Connection refused"))));
        assertFalse(ChatModelClient.isTimeout(null));
    }

    @Test
    void shouldMapHttpErrorsToExpectedErrorCodes() {
        assertEquals("MODEL_AUTH_FAILED", ChatModelClient.mapHttpError(401).code());
        assertEquals("MODEL_AUTH_FAILED", ChatModelClient.mapHttpError(403).code());
        assertEquals("MODEL_RATE_LIMITED", ChatModelClient.mapHttpError(429).code());
        assertEquals("MODEL_ERROR", ChatModelClient.mapHttpError(500).code());
    }
}
