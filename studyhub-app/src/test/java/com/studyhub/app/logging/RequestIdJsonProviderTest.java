package com.studyhub.app.logging;

import ch.qos.logback.classic.spi.LoggingEvent;
import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.io.StringWriter;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RequestIdJsonProviderTest {

    @Test
    void alwaysWritesRequestIdWithPlaceholderOutsideRequests() throws Exception {
        assertEquals("req-log-1", render(Map.of("requestId", "req-log-1")));
        assertEquals("-", render(Map.of()));
    }

    private String render(Map<String, String> mdc) throws Exception {
        LoggingEvent event = new LoggingEvent();
        event.setMDCPropertyMap(mdc);
        RequestIdJsonProvider provider = new RequestIdJsonProvider();
        provider.start();
        StringWriter output = new StringWriter();
        try (var generator = new JsonFactory().createGenerator(output)) {
            generator.writeStartObject();
            provider.writeTo(generator, event);
            generator.writeEndObject();
        }
        JsonNode json = new ObjectMapper().readTree(output.toString());
        return json.get("requestId").asText();
    }
}
