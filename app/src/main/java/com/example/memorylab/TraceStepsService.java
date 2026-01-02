package com.example.memorylab;

import io.opentelemetry.instrumentation.annotations.SpanAttribute;
import io.opentelemetry.instrumentation.annotations.WithSpan;
import org.springframework.stereotype.Service;

@Service
public class TraceStepsService {

    @WithSpan("traceDemo.stepOne")
    public void stepOne(@SpanAttribute("workMs") long workMillis,
                        @SpanAttribute("nestedMs") long nestedMillis) {
        simulateWork(workMillis);
        nestedStep(nestedMillis);
    }

    @WithSpan("traceDemo.stepTwo")
    public void stepTwo(@SpanAttribute("workMs") long workMillis) {
        simulateWork(workMillis);
    }

    @WithSpan("traceDemo.nestedStep")
    public void nestedStep(@SpanAttribute("workMs") long workMillis) {
        simulateWork(workMillis);
    }

    private void simulateWork(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
