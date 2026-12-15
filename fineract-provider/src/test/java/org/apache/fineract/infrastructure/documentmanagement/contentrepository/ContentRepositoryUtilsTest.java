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
package org.apache.fineract.infrastructure.documentmanagement.contentrepository;

import static org.junit.Assert.assertArrayEquals;

import java.util.Base64;
import java.util.Random;

import org.junit.Test;

/**
 * POST /clients/{id}/images and /staff/{id}/images returned 500 ("Illegal base64 character a") after the upgrade
 * swapped iText's lenient decoder for the strict Base64.getDecoder(): uploads arrive wrapped at 76 characters.
 */
public class ContentRepositoryUtilsTest {

    private final byte[] image = new byte[300];

    {
        new Random(42).nextBytes(this.image);
    }

    @Test
    public void decodesBase64WrappedIntoLines() {
        String wrapped = Base64.getMimeEncoder().encodeToString(this.image);
        String withUnixNewlines = wrapped.replace("\r\n", "\n");

        assertArrayEquals(this.image, ContentRepositoryUtils.decodeBase64Image(wrapped));
        assertArrayEquals(this.image, ContentRepositoryUtils.decodeBase64Image(withUnixNewlines));
    }

    @Test
    public void decodesBase64OnOneLine() {
        assertArrayEquals(this.image, ContentRepositoryUtils.decodeBase64Image(Base64.getEncoder().encodeToString(this.image)));
    }
}
