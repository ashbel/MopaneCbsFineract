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
package org.apache.fineract.infrastructure.core.exceptionmapper;

import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.Response.Status;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;

import org.apache.fineract.infrastructure.core.data.ApiGlobalErrorResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Scope;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.stereotype.Component;

/**
 * Maps a {@link ConcurrencyFailureException} that is still failing after the command retries
 * ({@code PortfolioCommandSourceWritePlatformServiceImpl}) to HTTP 409 Conflict instead of 500.
 *
 * It covers optimistic-lock failures ({@code ObjectOptimisticLockingFailureException}, e.g. two repayments on the
 * same loan at once) and lock-acquisition failures ({@code CannotAcquireLockException}). The request was rolled back
 * and nothing was written, so the client can safely retry it.
 */
@Provider
@Component
@Scope("singleton")
public class ConcurrencyFailureExceptionMapper implements ExceptionMapper<ConcurrencyFailureException> {

    private static final Logger LOG = LoggerFactory.getLogger(ConcurrencyFailureExceptionMapper.class);

    public static final String GLOBALISATION_CODE = "error.msg.platform.concurrent.modification";
    public static final String DEFAULT_USER_MESSAGE = "The data was changed by another request at the same time. Nothing was saved; retry the request.";

    @Override
    public Response toResponse(final ConcurrencyFailureException exception) {
        LOG.warn("Concurrent modification, returning 409: {}", exception.getMessage());
        final ApiGlobalErrorResponse conflict = ApiGlobalErrorResponse.conflict(GLOBALISATION_CODE, DEFAULT_USER_MESSAGE);
        return Response.status(Status.CONFLICT).entity(conflict).type(MediaType.APPLICATION_JSON).build();
    }
}
