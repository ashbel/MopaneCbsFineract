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
package org.apache.fineract.portfolio.interestratechart.service;

import static org.apache.fineract.portfolio.interestratechart.InterestRateChartApiConstants.INTERESTRATE_CHART_RESOURCE_NAME;
import org.apache.fineract.portfolio.savings.exception.FixedDepositProductNotFoundException;
import org.apache.fineract.portfolio.savings.domain.FixedDepositProductRepository;
import org.apache.fineract.portfolio.savings.domain.FixedDepositProduct;
import org.apache.fineract.portfolio.interestratechart.InterestRateChartApiConstants;
import org.apache.fineract.infrastructure.core.exception.PlatformApiDataValidationException;
import org.apache.fineract.infrastructure.core.data.DataValidatorBuilder;
import org.apache.fineract.infrastructure.core.data.ApiParameterError;
import java.util.List;
import java.util.Collections;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;

import org.apache.fineract.infrastructure.core.api.JsonCommand;
import org.apache.fineract.infrastructure.core.data.CommandProcessingResult;
import org.apache.fineract.infrastructure.core.data.CommandProcessingResultBuilder;
import org.apache.fineract.infrastructure.security.service.PlatformSecurityContext;
import org.apache.fineract.portfolio.interestratechart.data.InterestRateChartDataValidator;
import org.apache.fineract.portfolio.interestratechart.data.InterestRateChartRepositoryWrapper;
import org.apache.fineract.portfolio.interestratechart.domain.InterestRateChart;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class InterestRateChartWritePlatformServiceJpaRepositoryImpl implements InterestRateChartWritePlatformService {

    @SuppressWarnings("unused")
    private final static Logger logger = LoggerFactory.getLogger(InterestRateChartWritePlatformServiceJpaRepositoryImpl.class);
    @SuppressWarnings("unused")
    private final PlatformSecurityContext context;
    private final InterestRateChartDataValidator interestRateChartDataValidator;
    private final InterestRateChartAssembler interestRateChartAssembler;
    private final InterestRateChartRepositoryWrapper interestRateChartRepository;
    private final FixedDepositProductRepository depositProductRepository;

    @Autowired
    public InterestRateChartWritePlatformServiceJpaRepositoryImpl(PlatformSecurityContext context,
            final InterestRateChartDataValidator interestRateChartDataValidator,
            final InterestRateChartAssembler interestRateChartAssembler,
            final InterestRateChartRepositoryWrapper interestRateChartRepository,
            final FixedDepositProductRepository depositProductRepository) {
        this.context = context;
        this.interestRateChartDataValidator = interestRateChartDataValidator;
        this.interestRateChartAssembler = interestRateChartAssembler;
        this.interestRateChartRepository = interestRateChartRepository;
        this.depositProductRepository = depositProductRepository;
    }

    @Override
    @Transactional
    public CommandProcessingResult create(JsonCommand command) {
        this.interestRateChartDataValidator.validateForCreate(command.json());

        // the chart belongs to a fixed or recurring deposit product: its slabs take the product's currency, and it must
        // not overlap the product's other charts
        final Long productId = command.longValueOfParameterNamed(InterestRateChartApiConstants.productIdParamName);
        final FixedDepositProduct product = this.depositProductRepository.findById(productId)
                .orElseThrow(() -> new FixedDepositProductNotFoundException(productId));
        final InterestRateChart interestRateChart = this.interestRateChartAssembler.assembleFrom(command, product.currency().getCode());

        final List<ApiParameterError> dataValidationErrors = new ArrayList<>();
        product.validateChart(new DataValidatorBuilder(dataValidationErrors).resource(INTERESTRATE_CHART_RESOURCE_NAME),
                interestRateChart);
        if (!dataValidationErrors.isEmpty()) { throw new PlatformApiDataValidationException(dataValidationErrors); }

        this.interestRateChartRepository.saveAndFlush(interestRateChart);
        product.addChart(interestRateChart);
        this.depositProductRepository.saveAndFlush(product);

        final Long interestRateChartId = interestRateChart.getId();

        return new CommandProcessingResultBuilder() //
                .withCommandId(command.commandId()) //
                .withEntityId(interestRateChartId) //
                .build();
    }

    @Override
    @Transactional
    public CommandProcessingResult update(Long interestRateChartId, JsonCommand command) {
        this.interestRateChartDataValidator.validateUpdate(command.json());
        final Map<String, Object> changes = new LinkedHashMap<>(20);
        final InterestRateChart interestRateChart = this.interestRateChartAssembler.assembleFrom(interestRateChartId);

        // checked against the other charts of its product, in the product's currency (a chart that belongs to none has
        // none to check against)
        final FixedDepositProduct product = this.depositProductRepository.findByChartId(interestRateChartId);
        if (product == null && command.hasParameter(InterestRateChartApiConstants.chartSlabs)) {
            // a chart saved without a product (possible before productId was required) has no currency for its slabs
            final List<ApiParameterError> dataValidationErrors = new ArrayList<>();
            new DataValidatorBuilder(dataValidationErrors).resource(INTERESTRATE_CHART_RESOURCE_NAME)
                    .parameter(InterestRateChartApiConstants.chartSlabs)
                    .failWithCode("not.supported.for.chart.without.product");
            throw new PlatformApiDataValidationException(dataValidationErrors);
        }
        interestRateChart.update(command, changes, product == null ? Collections.<InterestRateChart> emptySet() : product.setOfCharts(),
                product == null ? null : product.currency().getCode());

        this.interestRateChartRepository.saveAndFlush(interestRateChart);

        return new CommandProcessingResultBuilder() //
                .withCommandId(command.commandId()) //
                .withEntityId(interestRateChartId) //
                .with(changes).build();
    }

    @Override
    @Transactional
    public CommandProcessingResult deleteChart(Long chartId) {
        final InterestRateChart chart = this.interestRateChartRepository.findOneWithNotFoundDetection(chartId);
        // deposit accounts keep their own copy of the chart they took, so only the product refers to it
        final FixedDepositProduct product = this.depositProductRepository.findByChartId(chartId);
        if (product != null) {
            product.removeChart(chart);
            this.depositProductRepository.saveAndFlush(product);
        }

        this.interestRateChartRepository.delete(chart);
        return new CommandProcessingResultBuilder() //
                .withEntityId(chartId) //
                .build();
    }

}