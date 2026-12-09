package com.studyhub.app.config;

import org.slf4j.MDC;
import org.springframework.core.task.TaskDecorator;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * 将提交任务时的 MDC 上下文复制到工作线程，并在任务结束后恢复线程原上下文。
 */
@Component
public class MdcTaskDecorator implements TaskDecorator {

    @Override
    public Runnable decorate(Runnable runnable) {
        Map<String, String> submittedContext = MDC.getCopyOfContextMap();
        return () -> {
            Map<String, String> workerContext = MDC.getCopyOfContextMap();
            if (submittedContext == null || submittedContext.isEmpty()) {
                MDC.clear();
            } else {
                MDC.setContextMap(submittedContext);
            }
            try {
                runnable.run();
            } finally {
                if (workerContext == null || workerContext.isEmpty()) {
                    MDC.clear();
                } else {
                    MDC.setContextMap(workerContext);
                }
            }
        };
    }
}
