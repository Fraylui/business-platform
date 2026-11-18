package com.businessplatform.identity;

/** Delivers account messages. The provider can change without touching the recovery rules. */
public interface MailSender {

    record Mail(String to, String subject, String text) {}

    void send(Mail mail);
}
