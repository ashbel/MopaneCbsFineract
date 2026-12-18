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
package org.apache.fineract.integrationtests.common.shares;

import static org.junit.Assert.assertEquals;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

import org.apache.fineract.integrationtests.common.ClientHelper;
import org.apache.fineract.integrationtests.common.Utils;
import org.apache.fineract.integrationtests.common.savings.SavingsAccountHelper;
import org.junit.Before;
import org.junit.Test;

import io.restassured.builder.RequestSpecBuilder;
import io.restassured.builder.ResponseSpecBuilder;
import io.restassured.http.ContentType;
import io.restassured.specification.RequestSpecification;
import io.restassured.specification.ResponseSpecification;

/**
 * Date rules of share accounts, as clients see them: the order of approval, activation, purchases, redemptions and
 * closure, the lock-in period, the dividend period, and the dates in error messages. Written against the Joda-Time code and kept passing
 * after the move to java.time.
 */
@SuppressWarnings({ "rawtypes", "unchecked" })
public class ShareAccountDatesIntegrationTest {

    private RequestSpecification requestSpec;
    private ResponseSpecification responseSpec;
    private ResponseSpecification badRequest;

    @Before
    public void setup() {
        Utils.initializeRESTAssured();
        this.requestSpec = new RequestSpecBuilder().setContentType(ContentType.JSON).build();
        this.requestSpec.header("Authorization", "Basic " + Utils.loginIntoServerAndGetBase64EncodedAuthenticationKey());
        this.responseSpec = new ResponseSpecBuilder().expectStatusCode(200).build();
        this.badRequest = new ResponseSpecBuilder().expectStatusCode(400).build();
    }

    @Test
    public void shareAccountDateRules() {
        final Integer productId = ShareProductTransactionHelper.createShareProduct(new ShareProductHelper().build(), this.requestSpec,
                this.responseSpec);
        final Integer clientId = ClientHelper.createClient(this.requestSpec, this.responseSpec);
        final Integer savingsId = SavingsAccountHelper.openSavingsAccount(this.requestSpec, this.responseSpec, clientId, "1000");
        // a one-month lock-in from 31 January ends on 29 February 2016 (month-end clamp)
        final String json = new ShareAccountHelper().withClientId(String.valueOf(clientId)).withProductId(String.valueOf(productId))
                .withExternalId(Utils.randomNameGenerator("SHARE_", 8)).withSavingsAccountId(String.valueOf(savingsId))
                .withSubmittedDate("31 January 2016").withApplicationDate("31 January 2016").withRequestedShares("50").build()
                .replaceFirst("\\{", "{\"lockinPeriodFrequency\":1,\"lockinPeriodFrequencyType\":2,");
        final Integer accountId = ShareAccountTransactionHelper.createShareAccount(json, this.requestSpec, this.responseSpec);

        assertError(accountId, "approve", "\"approvedDate\":\"30 January 2016\"",
                "validation.msg.sharesaccount.approved.date.cannot.be.before.submitted.date", "31 January 2016");
        command(accountId, "approve", "\"approvedDate\":\"31 January 2016\"");
        assertError(accountId, "activate", "\"activatedDate\":\"30 January 2016\"",
                "validation.msg.sharesaccount.cannot.be.before.approved.date", "31 January 2016");
        command(accountId, "activate", "\"activatedDate\":\"31 January 2016\"");

        assertError(accountId, "applyadditionalshares", "\"requestedDate\":\"30 January 2016\",\"requestedShares\":\"10\"",
                "validation.msg.sharesaccount.purchase.transaction.date.cannot.be.before.existing.transactions",
                Arrays.asList(2016, 1, 30));
        command(accountId, "applyadditionalshares", "\"requestedDate\":\"15 February 2016\",\"requestedShares\":\"10\"");

        assertError(accountId, "redeemshares", "\"requestedDate\":\"28 February 2016\",\"requestedShares\":\"5\"",
                "validation.msg.sharesaccount.cannot.be.redeemed.due.to.lockinperiod", 5);
        command(accountId, "redeemshares", "\"requestedDate\":\"29 February 2016\",\"requestedShares\":\"5\"");
        assertError(accountId, "redeemshares", "\"requestedDate\":\"20 February 2016\",\"requestedShares\":\"5\"",
                "validation.msg.sharesaccount.redeem.transaction.date.cannot.be.before.existing.transactions",
                Arrays.asList(2016, 2, 20));

        assertError(accountId, "close", "\"closedDate\":\"10 February 2016\"",
                "validation.msg.sharesaccount.share.account.cannot.be.closed.before.existing.transactions", Arrays.asList(2016, 2, 10));
        command(accountId, "close", "\"closedDate\":\"10 March 2016\"");

        final Map account = ShareAccountTransactionHelper.retrieveShareAccount(accountId, this.requestSpec, this.responseSpec);
        final Map timeline = (Map) account.get("timeline");
        assertEquals(Arrays.asList(2016, 1, 31), timeline.get("submittedOnDate"));
        assertEquals(Arrays.asList(2016, 1, 31), timeline.get("approvedDate"));
        assertEquals(Arrays.asList(2016, 1, 31), timeline.get("activatedDate"));
        assertEquals(Arrays.asList(2016, 3, 10), timeline.get("closedDate"));
        final List<Map> purchased = (List<Map>) account.get("purchasedShares");
        assertEquals(4, purchased.size());
        assertEquals(Arrays.asList(2016, 1, 31), purchased.get(0).get("purchasedDate"));
        assertEquals(Arrays.asList(2016, 2, 15), purchased.get(1).get("purchasedDate"));
        assertEquals(Arrays.asList(2016, 2, 29), purchased.get(2).get("purchasedDate"));
        assertEquals(Arrays.asList(2016, 3, 10), purchased.get(3).get("purchasedDate"));
        assertEquals("purchasedSharesType.redeemed", ((Map) purchased.get(3).get("type")).get("code"));
        assertEquals(45, purchased.get(3).get("numberOfShares"));
    }

    @Test
    public void dividendPeriodMustEndAfterItStarts() {
        final Integer productId = ShareProductTransactionHelper.createShareProduct(new ShareProductHelper().build(), this.requestSpec,
                this.responseSpec);
        final List<Map> errors = Utils.performServerPost(this.requestSpec, this.badRequest,
                "/fineract-provider/api/v1/shareproduct/" + productId + "/dividend?" + Utils.TENANT_IDENTIFIER,
                body("\"dividendPeriodStartDate\":\"01 April 2016\",\"dividendPeriodEndDate\":\"01 January 2016\",\"dividendAmount\":\"500\""),
                "errors");
        assertEquals(1, errors.size());
        assertEquals("validation.msg.sharesproduct.dividend.processing.dividendPeriodStartDate.is.less.than.date",
                errors.get(0).get("userMessageGlobalisationCode"));
        assertEquals("The dividendPeriodStartDate must be greter than provided date2016-04-01", errors.get(0).get("defaultUserMessage"));
        final List args = (List) errors.get(0).get("args");
        assertEquals(Arrays.asList(2016, 1, 1), ((Map) args.get(0)).get("value"));
        assertEquals(Arrays.asList(2016, 4, 1), ((Map) args.get(1)).get("value"));
    }

    private String url(final Integer accountId, final String command) {
        return "/fineract-provider/api/v1/accounts/share/" + accountId + "?command=" + command + "&" + Utils.TENANT_IDENTIFIER;
    }

    private static String body(final String fields) {
        return "{\"locale\":\"en\",\"dateFormat\":\"dd MMMM yyyy\"," + fields + "}";
    }

    private void command(final Integer accountId, final String command, final String fields) {
        Utils.performServerPost(this.requestSpec, this.responseSpec, url(accountId, command), body(fields), "resourceId");
    }

    private void assertError(final Integer accountId, final String command, final String fields, final String code,
            final Object firstArg) {
        final List<Map> errors = Utils.performServerPost(this.requestSpec, this.badRequest, url(accountId, command), body(fields),
                "errors");
        assertEquals(1, errors.size());
        assertEquals(code, errors.get(0).get("userMessageGlobalisationCode"));
        assertEquals(firstArg, ((Map) ((List) errors.get(0).get("args")).get(0)).get("value"));
    }
}
