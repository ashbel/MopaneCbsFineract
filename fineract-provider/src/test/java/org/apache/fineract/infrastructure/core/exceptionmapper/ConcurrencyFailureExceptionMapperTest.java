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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.Provider;

import org.apache.fineract.infrastructure.core.data.ApiGlobalErrorResponse;
import org.junit.Test;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

/**
 * A command that still conflicts after its retries used to reach Jersey unmapped and return 500. It must return 409
 * so clients know nothing was saved and the request can be retried.
 */
public class ConcurrencyFailureExceptionMapperTest {

    private final ConcurrencyFailureExceptionMapper mapper = new ConcurrencyFailureExceptionMapper();

    @Test
    public void optimisticLockFailureIsConflict() {
        Response response = this.mapper.toResponse(new ObjectOptimisticLockingFailureException(
                "The object [Loan] cannot be updated because it has changed or been deleted since it was last read.", null));

        assertConflict(response);
    }

    @Test
    public void lockAcquisitionFailureIsConflict() {
        Response response = this.mapper.toResponse(new CannotAcquireLockException("Deadlock found when trying to get lock"));

        assertConflict(response);
    }

    @Test
    public void isRegisteredAsJerseyProvider() {
        // WebXmlConfiguration registers providers by package scan, so the annotation is what wires the mapper in.
        assertNotNull(ConcurrencyFailureExceptionMapper.class.getAnnotation(Provider.class));
    }

    private static void assertConflict(Response response) {
        assertEquals(409, response.getStatus());
        assertEquals(MediaType.APPLICATION_JSON_TYPE, response.getMediaType());
        ApiGlobalErrorResponse body = (ApiGlobalErrorResponse) response.getEntity();
        assertEquals("409", body.getHttpStatusCode());
        assertEquals(ConcurrencyFailureExceptionMapper.GLOBALISATION_CODE, body.getUserMessageGlobalisationCode());
        assertEquals(1, body.getErrors().size());
    }
}
