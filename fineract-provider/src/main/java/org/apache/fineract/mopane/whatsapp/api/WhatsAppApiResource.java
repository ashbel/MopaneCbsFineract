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
package org.apache.fineract.mopane.whatsapp.api;

import java.util.Collection;

import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;

import org.apache.fineract.infrastructure.core.api.ApiRequestParameterHelper;
import org.apache.fineract.infrastructure.core.data.CommandProcessingResult;
import org.apache.fineract.infrastructure.core.serialization.ApiRequestJsonSerializationSettings;
import org.apache.fineract.infrastructure.core.serialization.DefaultToApiJsonSerializer;
import org.apache.fineract.infrastructure.core.serialization.ToApiJsonSerializer;
import org.apache.fineract.infrastructure.security.service.PlatformSecurityContext;
import org.apache.fineract.mopane.whatsapp.data.WhatsAppConstants;
import org.apache.fineract.mopane.whatsapp.data.WhatsAppNotificationTypeData;
import org.apache.fineract.mopane.whatsapp.service.WhatsAppNotificationTypeReadPlatformService;
import org.apache.fineract.mopane.whatsapp.service.WhatsAppNotificationTypeWritePlatformService;
import org.apache.fineract.mopane.whatsapp.service.WhatsAppWebhookService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;

@Path("/whatsapp")
@Component
@Scope("singleton")
public class WhatsAppApiResource {

    private final PlatformSecurityContext context;
    private final WhatsAppNotificationTypeReadPlatformService readPlatformService;
    private final WhatsAppNotificationTypeWritePlatformService writePlatformService;
    private final WhatsAppWebhookService webhookService;
    private final DefaultToApiJsonSerializer<WhatsAppNotificationTypeData> toApiJsonSerializer;
    private final ToApiJsonSerializer<CommandProcessingResult> commandSerializer;
    private final ApiRequestParameterHelper apiRequestParameterHelper;

    @Autowired
    public WhatsAppApiResource(final PlatformSecurityContext context, final WhatsAppNotificationTypeReadPlatformService readPlatformService,
            final WhatsAppNotificationTypeWritePlatformService writePlatformService, final WhatsAppWebhookService webhookService,
            final DefaultToApiJsonSerializer<WhatsAppNotificationTypeData> toApiJsonSerializer,
            final ToApiJsonSerializer<CommandProcessingResult> commandSerializer,
            final ApiRequestParameterHelper apiRequestParameterHelper) {
        this.context = context;
        this.readPlatformService = readPlatformService;
        this.writePlatformService = writePlatformService;
        this.webhookService = webhookService;
        this.toApiJsonSerializer = toApiJsonSerializer;
        this.commandSerializer = commandSerializer;
        this.apiRequestParameterHelper = apiRequestParameterHelper;
    }

    @GET
    @Path("notificationtypes")
    @Consumes({ MediaType.APPLICATION_JSON })
    @Produces({ MediaType.APPLICATION_JSON })
    public String retrieveNotificationTypes(@QueryParam("audience") final String audience, @Context final UriInfo uriInfo) {
        this.context.authenticatedUser().validateHasPermissionTo(WhatsAppConstants.PERMISSION_READ);
        final Collection<WhatsAppNotificationTypeData> types = this.readPlatformService.retrieveAll(audience);
        final ApiRequestJsonSerializationSettings settings = this.apiRequestParameterHelper.process(uriInfo.getQueryParameters());
        return this.toApiJsonSerializer.serialize(settings, types);
    }

    @GET
    @Path("notificationtypes/{typeId}")
    @Consumes({ MediaType.APPLICATION_JSON })
    @Produces({ MediaType.APPLICATION_JSON })
    public String retrieveOne(@PathParam("typeId") final Long typeId, @Context final UriInfo uriInfo) {
        this.context.authenticatedUser().validateHasPermissionTo(WhatsAppConstants.PERMISSION_READ);
        final WhatsAppNotificationTypeData type = this.readPlatformService.retrieveOne(typeId);
        final ApiRequestJsonSerializationSettings settings = this.apiRequestParameterHelper.process(uriInfo.getQueryParameters());
        return this.toApiJsonSerializer.serialize(settings, type);
    }

    @PUT
    @Path("notificationtypes/{typeId}")
    @Consumes({ MediaType.APPLICATION_JSON })
    @Produces({ MediaType.APPLICATION_JSON })
    public String updateNotificationType(@PathParam("typeId") final Long typeId, final String apiRequestBodyAsJson) {
        final CommandProcessingResult result = this.writePlatformService.update(typeId, apiRequestBodyAsJson);
        return this.commandSerializer.serialize(result);
    }

    @GET
    @Path("webhook")
    @Produces({ MediaType.TEXT_PLAIN })
    public Response verifyWebhook(@QueryParam("hub.mode") final String mode, @QueryParam("hub.verify_token") final String verifyToken,
            @QueryParam("hub.challenge") final String challenge) {
        final String response = this.webhookService.verifySubscription(mode, verifyToken, challenge);
        if (response == null) {
            return Response.status(Response.Status.FORBIDDEN).build();
        }
        return Response.ok(response).build();
    }

    @POST
    @Path("webhook")
    @Consumes({ MediaType.APPLICATION_JSON })
    @Produces({ MediaType.APPLICATION_JSON })
    public Response receiveWebhook(@HeaderParam("X-Hub-Signature-256") final String signature, final String payload) {
        if (!this.webhookService.isValidSignature(payload, signature)) {
            return Response.status(Response.Status.FORBIDDEN).build();
        }
        this.webhookService.handlePayload(payload);
        return Response.ok().build();
    }
}
