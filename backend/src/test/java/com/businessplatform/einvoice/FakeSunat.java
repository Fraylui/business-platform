package com.businessplatform.einvoice;

import com.businessplatform.einvoice.application.port.ElectronicReceiptChannel;
import java.nio.charset.StandardCharsets;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Answers like SUNAT would, from queues the test fills, and remembers what was sent. A call with nothing queued fails
 * the test, unless the fake is silent: then it answers like an absent tax office.
 */
final class FakeSunat implements ElectronicReceiptChannel {

    final Deque<Answer> bills = new ConcurrentLinkedDeque<>();
    final Deque<Answer> summaries = new ConcurrentLinkedDeque<>();
    final Deque<Answer> statuses = new ConcurrentLinkedDeque<>();
    /** File names of invoices and notes sent one by one. */
    final List<String> billsSent = new CopyOnWriteArrayList<>();
    /** File name, a space and the signed XML of every summary sent. */
    final List<String> summariesSent = new CopyOnWriteArrayList<>();
    private final boolean silent;

    private FakeSunat(boolean silent) {
        this.silent = silent;
    }

    static FakeSunat strict() {
        return new FakeSunat(false);
    }

    static FakeSunat silent() {
        return new FakeSunat(true);
    }

    /** A final answer with its constancy, as SUNAT gives for accepted, observed and rejected documents. */
    static Answer answer(String code, String description, String... notes) {
        return new Answer(code, description, List.of(notes), new byte[] {1}, null);
    }

    static Answer ticket(String ticket) {
        return new Answer("98", "procesando", List.of(), null, ticket);
    }

    static Answer stillProcessing() {
        return new Answer("98", "procesando", List.of(), null, null);
    }

    @Override
    public Answer sendBill(Access access, String fileName, byte[] signedXml) {
        billsSent.add(fileName);
        return next(bills, "sendBill");
    }

    @Override
    public Answer sendSummary(Access access, String fileName, byte[] signedXml) {
        summariesSent.add(fileName + " " + new String(signedXml, StandardCharsets.UTF_8));
        return next(summaries, "sendSummary");
    }

    @Override
    public Answer status(Access access, String ticket) {
        return next(statuses, "getStatus");
    }

    private Answer next(Deque<Answer> queue, String operation) {
        var answer = queue.pollFirst();
        if (answer != null) {
            return answer;
        }
        if (silent) {
            return Answer.nothing("SUNAT no responde");
        }
        throw new AssertionError("Unexpected " + operation + ": the test queued no answer for it");
    }
}
