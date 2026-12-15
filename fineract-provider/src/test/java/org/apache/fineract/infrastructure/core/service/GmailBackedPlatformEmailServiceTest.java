/**
 * Licensed to the Apache Software Foundation (ASF) under one
 * or more contributor license agreements. See the NOTICE file
 * distributed with this work for additional information
 * regarding copyright ownership. The ASF licenses this file
 * to you under the Apache License, Version 2.0 (the
 * "License"); you may not use this file except in compliance
 * with the License. You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied. See the License for the
 * specific language governing permissions and limitations
 * under the License.
 */
package org.apache.fineract.infrastructure.core.service;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

import jakarta.mail.Address;
import jakarta.mail.Message;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;

import org.apache.fineract.infrastructure.configuration.data.SMTPCredentialsData;
import org.apache.fineract.infrastructure.configuration.service.ExternalServicesPropertiesReadPlatformService;
import org.apache.fineract.infrastructure.core.domain.EmailDetail;
import org.junit.Test;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSenderImpl;

public class GmailBackedPlatformEmailServiceTest {

    /** Captures what would have gone to the SMTP server instead of opening a connection. */
    private static final class CapturingMailSender extends JavaMailSenderImpl {

        private final List<MimeMessage> sent = new ArrayList<>();
        private RuntimeException failure;

        @Override
        protected void doSend(final MimeMessage[] mimeMessages, final Object[] originalMessages) {
            if (this.failure != null) {
                throw this.failure;
            }
            for (final MimeMessage message : mimeMessages) {
                this.sent.add(message);
            }
        }
    }

    private final CapturingMailSender mailSender = new CapturingMailSender();

    private GmailBackedPlatformEmailService serviceWith(final SMTPCredentialsData credentials) {
        final ExternalServicesPropertiesReadPlatformService properties = mock(ExternalServicesPropertiesReadPlatformService.class);
        when(properties.getSMTPCredentials()).thenReturn(credentials);
        return new GmailBackedPlatformEmailService(properties, () -> this.mailSender);
    }

    @Test
    public void buildsTheMessageAndAppliesTheTenantSmtpSettings() throws Exception {
        serviceWith(new SMTPCredentialsData("mailer@example.org", "s3cret", "smtp.example.org", "587", true))
                .sendDefinedEmail(new EmailDetail("Statement ready", "Your statement is attached.", "jane@example.com", "Jane Doe"));

        assertEquals(1, this.mailSender.sent.size());
        final MimeMessage message = this.mailSender.sent.get(0);

        final Address[] from = message.getFrom();
        assertEquals(1, from.length);
        assertEquals("mailer@example.org", ((InternetAddress) from[0]).getAddress());
        assertEquals("mailer@example.org", ((InternetAddress) from[0]).getPersonal());

        final Address[] to = message.getRecipients(Message.RecipientType.TO);
        assertEquals(1, to.length);
        assertEquals("jane@example.com", ((InternetAddress) to[0]).getAddress());
        assertEquals("Jane Doe", ((InternetAddress) to[0]).getPersonal());

        assertEquals("Statement ready", message.getSubject());
        assertEquals("Your statement is attached.", message.getContent());
        assertTrue(message.getContentType(), message.getContentType().startsWith("text/plain"));
        assertNotNull(message.getSentDate());

        assertEquals("smtp.example.org", this.mailSender.getHost());
        assertEquals("the configured port was never read before either", 25, this.mailSender.getPort());
        assertEquals("mailer@example.org", this.mailSender.getUsername());
        assertEquals("s3cret", this.mailSender.getPassword());

        final Properties smtp = this.mailSender.getJavaMailProperties();
        assertEquals("true", smtp.getProperty("mail.smtp.auth"));
        assertEquals("true", smtp.getProperty("mail.smtp.starttls.enable"));
        assertEquals("60000", smtp.getProperty("mail.smtp.timeout"));
        assertEquals("60000", smtp.getProperty("mail.smtp.connectiontimeout"));
        assertEquals("smtp", smtp.getProperty("mail.transport.protocol"));
    }

    @Test
    public void leavesStartTlsOffWhenTheTenantDoesNotUseTls() {
        serviceWith(new SMTPCredentialsData("mailer@example.org", "s3cret", "smtp.example.org", "25", false))
                .sendDefinedEmail(new EmailDetail("s", "b", "jane@example.com", "Jane"));

        assertEquals("false", this.mailSender.getJavaMailProperties().getProperty("mail.smtp.starttls.enable"));
    }

    @Test
    public void sendToUserAccountAddressesTheNewUser() throws Exception {
        serviceWith(new SMTPCredentialsData("mailer@example.org", "s3cret", "smtp.example.org", "25", true))
                .sendToUserAccount("Mopane", "Jane Doe", "jane@example.com", "jdoe", "pw");

        final MimeMessage message = this.mailSender.sent.get(0);
        assertEquals("Welcome Jane Doe to Mopane", message.getSubject());
        assertEquals("jane@example.com", ((InternetAddress) message.getRecipients(Message.RecipientType.TO)[0]).getAddress());
        assertTrue(String.valueOf(message.getContent()).contains("username: jdoe\n"));
    }

    @Test
    public void wrapsSendFailuresInPlatformEmailSendException() {
        final MailSendException failure = new MailSendException("connection refused");
        this.mailSender.failure = failure;
        try {
            serviceWith(new SMTPCredentialsData("mailer@example.org", "s3cret", "smtp.example.org", "25", true))
                    .sendDefinedEmail(new EmailDetail("s", "b", "jane@example.com", "Jane"));
            fail("expected PlatformEmailSendException");
        } catch (final PlatformEmailSendException expected) {
            assertEquals(failure, expected.getCause());
        }
    }

    @Test
    public void refusesToSendWithoutAHost() {
        try {
            serviceWith(new SMTPCredentialsData("mailer@example.org", "s3cret", "", "25", true))
                    .sendDefinedEmail(new EmailDetail("s", "b", "jane@example.com", "Jane"));
            fail("expected PlatformEmailSendException");
        } catch (final PlatformEmailSendException expected) {
            assertTrue(this.mailSender.sent.isEmpty());
        }
    }
}
