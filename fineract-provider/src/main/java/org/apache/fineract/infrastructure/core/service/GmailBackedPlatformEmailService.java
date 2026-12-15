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

import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.Properties;
import java.util.function.Supplier;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;

import org.apache.commons.lang3.StringUtils;
import org.apache.fineract.infrastructure.configuration.data.SMTPCredentialsData;
import org.apache.fineract.infrastructure.configuration.service.ExternalServicesPropertiesReadPlatformService;
import org.apache.fineract.infrastructure.core.domain.EmailDetail;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

@Service
public class GmailBackedPlatformEmailService implements PlatformEmailService {

    /*
     * Kept as they were under commons-email 1.3.3, which this class used before: it never read the
     * configured port, so mail always went to port 25, and it set 60 second socket timeouts.
     */
    static final int SMTP_PORT = 25;
    static final String SOCKET_TIMEOUT_MS = "60000";

    private final ExternalServicesPropertiesReadPlatformService externalServicesReadPlatformService;
    private final Supplier<JavaMailSenderImpl> mailSenderFactory;

    @Autowired
    public GmailBackedPlatformEmailService(final ExternalServicesPropertiesReadPlatformService externalServicesReadPlatformService) {
        this(externalServicesReadPlatformService, JavaMailSenderImpl::new);
    }

    GmailBackedPlatformEmailService(final ExternalServicesPropertiesReadPlatformService externalServicesReadPlatformService,
            final Supplier<JavaMailSenderImpl> mailSenderFactory) {
        this.externalServicesReadPlatformService = externalServicesReadPlatformService;
        this.mailSenderFactory = mailSenderFactory;
    }

    @Override
    public void sendToUserAccount(String organisationName, String contactName,
                                  String address, String username, String unencodedPassword) {

        final String subject = "Welcome " + contactName + " to " + organisationName;
        final String body = "You are receiving this email as your email account: " +
                address + " has being used to create a user account for an organisation named [" +
                organisationName + "] on Mifos.\n" +
                "You can login using the following credentials:\nusername: " + username + "\n" +
                "password: " + unencodedPassword + "\n" +
                "You must change this password upon first log in using Uppercase, Lowercase, number and character.\n" +
                "Thank you and welcome to the organisation.";

        final EmailDetail emailDetail = new EmailDetail(subject, body, address, contactName);
        sendDefinedEmail(emailDetail);

    }

    @Override
    public void sendDefinedEmail(EmailDetail emailDetails) {
        final SMTPCredentialsData smtpCredentialsData = this.externalServicesReadPlatformService.getSMTPCredentials();
        final String authuser = smtpCredentialsData.getUsername();
        final String authpwd = smtpCredentialsData.getPassword();

        try {
            if (StringUtils.isEmpty(smtpCredentialsData.getHost())) {
                throw new MessagingException("Cannot find valid hostname for mail session");
            }
            final JavaMailSenderImpl mailSender = this.mailSenderFactory.get();
            mailSender.setHost(smtpCredentialsData.getHost());
            mailSender.setPort(SMTP_PORT);
            mailSender.setUsername(authuser);
            mailSender.setPassword(authpwd);
            mailSender.setDefaultEncoding(StandardCharsets.UTF_8.name());
            mailSender.setJavaMailProperties(javaMailProperties(smtpCredentialsData));

            final MimeMessage message = mailSender.createMimeMessage();
            final MimeMessageHelper helper = new MimeMessageHelper(message, StandardCharsets.UTF_8.name());
            helper.setFrom(authuser, authuser);
            helper.setTo(new InternetAddress(emailDetails.getAddress(), emailDetails.getContactName(), StandardCharsets.UTF_8.name()));
            helper.setSubject(emailDetails.getSubject());
            helper.setText(emailDetails.getBody());
            helper.setSentDate(new Date());

            mailSender.send(message);
        } catch (MessagingException | MailException | UnsupportedEncodingException e) {
            throw new PlatformEmailSendException(e);
        }
    }

    private static Properties javaMailProperties(final SMTPCredentialsData smtpCredentialsData) {
        final Properties properties = new Properties();
        properties.setProperty("mail.transport.protocol", "smtp");
        properties.setProperty("mail.debug", "false");
        properties.setProperty("mail.smtp.auth", "true");
        properties.setProperty("mail.smtp.starttls.enable", String.valueOf(smtpCredentialsData.isUseTLS()));
        properties.setProperty("mail.smtp.timeout", SOCKET_TIMEOUT_MS);
        properties.setProperty("mail.smtp.connectiontimeout", SOCKET_TIMEOUT_MS);
        return properties;
    }
}
