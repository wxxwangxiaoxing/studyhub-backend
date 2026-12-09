package com.studyhub.app.logging;

import ch.qos.logback.classic.spi.ILoggingEvent;
import com.fasterxml.jackson.core.JsonGenerator;
import com.studyhub.common.constant.RequestIdConstants;
import net.logstash.logback.composite.AbstractJsonProvider;

import java.io.IOException;

/**
 * 保证每条 JSON 日志都包含 requestId；非请求线程使用占位符。
 */
public class RequestIdJsonProvider extends AbstractJsonProvider<ILoggingEvent> {

    @Override
    public void writeTo(JsonGenerator generator, ILoggingEvent event) throws IOException {
        String requestId = event.getMDCPropertyMap().get(RequestIdConstants.MDC_KEY);
        generator.writeStringField(RequestIdConstants.MDC_KEY,
                RequestIdConstants.isValid(requestId) ? requestId : "-");
    }
}
