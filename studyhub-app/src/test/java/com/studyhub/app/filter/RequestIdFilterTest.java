package com.studyhub.app.filter;

import com.studyhub.common.constant.RequestIdConstants;
import jakarta.servlet.ServletException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RequestIdFilterTest {

    private final RequestIdFilter filter = new RequestIdFilter();

    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    @Test
    void validRequestIdIsPreservedInMdcAndResponse() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(RequestIdConstants.HEADER, "req-valid-1");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<String> insideMdc = new AtomicReference<>();

        filter.doFilter(request, response, (servletRequest, servletResponse) -> {
            insideMdc.set(MDC.get(RequestIdConstants.MDC_KEY));
            assertEquals("req-valid-1", response.getHeader(RequestIdConstants.HEADER));
        });

        assertEquals("req-valid-1", insideMdc.get());
        assertEquals("req-valid-1", response.getHeader(RequestIdConstants.HEADER));
        assertNull(MDC.get(RequestIdConstants.MDC_KEY));
    }

    @Test
    void invalidRequestIdIsReplacedWithUuid() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(RequestIdConstants.HEADER, "invalid request id");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (servletRequest, servletResponse) -> { });

        String requestId = response.getHeader(RequestIdConstants.HEADER);
        assertEquals(requestId, UUID.fromString(requestId).toString());
        assertNotEquals("invalid request id", requestId);
        assertNull(MDC.get(RequestIdConstants.MDC_KEY));
    }

    @Test
    void responseKeepsRequestIdWhenDownstreamThrows() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertThrows(ServletException.class, () -> filter.doFilter(request, response,
                (servletRequest, servletResponse) -> {
                    throw new ServletException("boom");
                }));

        assertEquals(response.getHeader(RequestIdConstants.HEADER),
                UUID.fromString(response.getHeader(RequestIdConstants.HEADER)).toString());
        assertNull(MDC.get(RequestIdConstants.MDC_KEY));
    }
}
