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
package org.apache.fineract.integrationtests;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Locale;

import org.apache.fineract.integrationtests.common.ClientHelper;
import org.apache.fineract.integrationtests.common.Utils;
import org.apache.fineract.integrationtests.common.loans.LoanApplicationTestBuilder;
import org.apache.fineract.integrationtests.common.loans.LoanProductTestBuilder;
import org.apache.fineract.integrationtests.common.loans.LoanStatusChecker;
import org.apache.fineract.integrationtests.common.loans.LoanTransactionHelper;
import org.junit.Before;
import org.junit.Test;

import io.restassured.builder.RequestSpecBuilder;
import io.restassured.builder.ResponseSpecBuilder;
import io.restassured.http.ContentType;
import io.restassured.specification.RequestSpecification;
import io.restassured.specification.ResponseSpecification;

/**
 * Business done on the tenant's "today" must be accepted whatever the server's own clock says. The default tenant is
 * in Asia/Kolkata; the server usually runs in UTC, which is a day behind the tenant from 18:30 to 24:00 UTC. Before
 * the server took "today" from the tenant, a loan disbursed on the tenant's today was rejected as future-dated in
 * that window.
 */
@SuppressWarnings({ "rawtypes" })
public class TenantTodayIntegrationTest {

    private static final ZoneId TENANT_ZONE = ZoneId.of("Asia/Kolkata");
    private static final DateTimeFormatter FORMAT = DateTimeFormatter.ofPattern("dd MMMM yyyy", Locale.US);

    private RequestSpecification requestSpec;
    private ResponseSpecification responseSpec;
    private LoanTransactionHelper loanTransactionHelper;

    @Before
    public void setup() {
        Utils.initializeRESTAssured();
        this.requestSpec = new RequestSpecBuilder().setContentType(ContentType.JSON).build();
        this.requestSpec.header("Authorization", "Basic " + Utils.loginIntoServerAndGetBase64EncodedAuthenticationKey());
        this.responseSpec = new ResponseSpecBuilder().expectStatusCode(200).build();
        this.loanTransactionHelper = new LoanTransactionHelper(this.requestSpec, this.responseSpec);
    }

    @Test
    public void loanCanBeApprovedDisbursedAndRepaidOnTheTenantsToday() {
        final LocalDate tenantToday = LocalDate.now(TENANT_ZONE);
        final String today = FORMAT.format(tenantToday);

        final Integer clientID = ClientHelper.createClient(this.requestSpec, this.responseSpec, FORMAT.format(tenantToday.minusYears(1)));

        final String productJSON = new LoanProductTestBuilder().withPrincipal("10,000.00").withNumberOfRepayments("4")
                .withRepaymentAfterEvery("1").withRepaymentTypeAsMonth().withinterestRatePerPeriod("1")
                .withInterestRateFrequencyTypeAsMonths().withAmortizationTypeAsEqualInstallments().withInterestTypeAsFlat().build(null);
        final Integer productID = this.loanTransactionHelper.getLoanProductId(productJSON);

        final String loanJSON = new LoanApplicationTestBuilder().withPrincipal("4,000.00").withLoanTermFrequency("4")
                .withLoanTermFrequencyAsMonths().withNumberOfRepayments("4").withRepaymentEveryAfter("1")
                .withRepaymentFrequencyTypeAsMonths().withInterestRatePerPeriod("1").withInterestTypeAsFlatBalance()
                .withAmortizationTypeAsEqualInstallments().withInterestCalculationPeriodTypeSameAsRepaymentPeriod()
                .withExpectedDisbursementDate(today).withSubmittedOnDate(today).build(clientID.toString(), productID.toString(), null);
        final Integer loanID = this.loanTransactionHelper.getLoanId(loanJSON);

        HashMap status = this.loanTransactionHelper.approveLoan(today, loanID);
        LoanStatusChecker.verifyLoanIsApproved(status);

        status = this.loanTransactionHelper.disburseLoan(today, loanID);
        LoanStatusChecker.verifyLoanIsActive(status);

        this.loanTransactionHelper.makeRepayment(today, Float.valueOf("100"), loanID);
    }
}
