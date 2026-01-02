package com.example.memorylab;

import io.opentelemetry.instrumentation.annotations.SpanAttribute;
import io.opentelemetry.instrumentation.annotations.WithSpan;
import org.springframework.stereotype.Service;

@Service
public class TraceDemoService {

    private final TraceStepsService traceStepsService;

    public TraceDemoService(TraceStepsService traceStepsService) {
        this.traceStepsService = traceStepsService;
    }

    @WithSpan("traceDemo.entry")
    public String runDemoCallGraph(
            @SpanAttribute("stepOneMs") long stepOneMillis,
            @SpanAttribute("stepTwoMs") long stepTwoMillis,
            @SpanAttribute("nestedMs") long nestedMillis
    ) {
        // self-invocation span
        selfStep(stepOneMillis / 2);

        // cross-bean spans
        traceStepsService.stepOne(stepOneMillis, nestedMillis);
        traceStepsService.stepTwo(stepTwoMillis);
        return "OK";
    }

    @WithSpan("traceDemo.selfStep")
    public void selfStep(@SpanAttribute("workMs") long workMs) {
        try {
            Thread.sleep(workMs);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
