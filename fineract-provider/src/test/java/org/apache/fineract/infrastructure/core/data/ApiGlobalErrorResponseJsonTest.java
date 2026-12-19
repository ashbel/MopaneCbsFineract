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
package org.apache.fineract.infrastructure.core.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.time.LocalDate;
import java.time.LocalDateTime;
import org.junit.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.introspect.AnnotationIntrospectorPair;
import com.fasterxml.jackson.databind.introspect.JacksonAnnotationIntrospector;
import com.fasterxml.jackson.module.jakarta.xmlbind.JakartaXmlBindAnnotationIntrospector;

/**
 * Error bodies must keep the {@code errors} field that Fineract clients read. Jersey 3's Jackson provider honours JAXB
 * annotations as well as Jackson's, so this mapper is configured the same way.
 */
public class ApiGlobalErrorResponseJsonTest {

    private final ObjectMapper jerseyLikeMapper = new ObjectMapper();

    {
        this.jerseyLikeMapper.setAnnotationIntrospector(new AnnotationIntrospectorPair(new JacksonAnnotationIntrospector(),
                new JakartaXmlBindAnnotationIntrospector(this.jerseyLikeMapper.getTypeFactory())));
    }

    @Test
    public void domainRuleViolationListsItsErrorsUnderErrors() throws Exception {
        ApiGlobalErrorResponse response = ApiGlobalErrorResponse.domainRuleViolation("error.msg.entry.required.in.datatable.[dt]",
                "The datatable [dt] needs to be filled in before the current action can be proceeded", "[dt]");

        JsonNode json = this.jerseyLikeMapper.readTree(this.jerseyLikeMapper.writeValueAsString(response));

        assertTrue(json.has("errors"));
        assertFalse(json.has("errorResponse"));
        assertEquals("error.msg.entry.required.in.datatable.[dt]", json.get("errors").get(0).get("userMessageGlobalisationCode").asText());
    }

    @Test
    public void dateArgumentIsWrittenAsYearMonthDay() throws Exception {
        // ClientUndoRejectAndWithdrawalIntegrationTest and the loan date validations put a date in the message args;
        // Jackson could not write it and the 403 became a 500.
        ApiGlobalErrorResponse response = ApiGlobalErrorResponse.domainRuleViolation("error.msg.clients.reopened.date.cannot.before.client.rejected.date",
                "The client reopened date cannot be before the client rejected date", LocalDate.of(2014, 3, 4));

        JsonNode args = this.jerseyLikeMapper.readTree(this.jerseyLikeMapper.writeValueAsString(response)).get("errors").get(0).get("args");

        assertEquals("[2014,3,4]", args.get(0).get("value").toString());
    }

    @Test
    public void dateParameterValueIsWrittenAsYearMonthDay() throws Exception {
        ApiParameterError error = ApiParameterError.parameterError("validation.msg.loan.expectedDisbursementDate.is.less.than.date",
                "The parameter expectedDisbursementDate is less than the submitted date", "expectedDisbursementDate");
        error.setValue(LocalDate.of(2016, 12, 1));

        JsonNode json = this.jerseyLikeMapper.readTree(this.jerseyLikeMapper.writeValueAsString(error));

        assertEquals("[2016,12,1]", json.get("value").toString());
    }

    @Test
    public void dateTimeParameterValueIsWrittenAsJodaWroteIt() throws Exception {
        // [year, month, day, hour, minute, second, millisecond], as Jackson 1 wrote a Joda LocalDateTime
        ApiParameterError error = ApiParameterError.parameterError("validation.msg.calendar.meetingTime.invalid",
                "The parameter meetingTime is invalid", "meetingTime");
        error.setValue(LocalDateTime.of(2016, 12, 1, 9, 5, 7, 250_000_000));

        JsonNode json = this.jerseyLikeMapper.readTree(this.jerseyLikeMapper.writeValueAsString(error));

        assertEquals("[2016,12,1,9,5,7,250]", json.get("value").toString());
    }

    @Test
    public void datesPassedOnAsOneVarargsArrayAreWrittenAsYearMonthDay() throws Exception {
        // DataValidatorBuilder.failWithCode passes its varargs on as one Object[] argument; the tax group's
        // "start date and end date both present" error put two dates there and the 400 became a 500.
        final java.util.List<ApiParameterError> errors = new java.util.ArrayList<>();
        new DataValidatorBuilder(errors).resource("tax.group").parameter("taxComponents.at.index.0")
                .failWithCode("start.date.end.date.both.should.not.be.present", LocalDate.of(2013, 1, 1),
                        LocalDate.of(2031, 1, 1));

        JsonNode args = this.jerseyLikeMapper.readTree(this.jerseyLikeMapper.writeValueAsString(errors.get(0))).get("args");

        assertEquals("[[2013,1,1],[2031,1,1]]", args.get(1).get("value").toString());
    }

    @Test
    public void anEmptyVarargsArrayIsStillAnEmptyList() throws Exception {
        final java.util.List<ApiParameterError> errors = new java.util.ArrayList<>();
        new DataValidatorBuilder(errors).resource("tax.group").parameter("component").failWithCode("dates.are.overlapping");

        JsonNode args = this.jerseyLikeMapper.readTree(this.jerseyLikeMapper.writeValueAsString(errors.get(0))).get("args");

        assertEquals("[]", args.get(1).get("value").toString());
    }
}
