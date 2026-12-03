# WhatsApp client engagement — UI handover (`mopane-cbs-ui`)

Frontend handover for the WhatsApp outbound channel (Meta Cloud API templates).

**Backend repo:** `MopaneCbsFineract`  
**UI repo:** `mopane-cbs-ui` (Community App / AngularJS) or React UI  
**API status:** Backend-only in this change — no UI yet  
**Package:** `org.apache.fineract.mopane.whatsapp`

This is an **additional** channel. SMS campaigns stay as they are. Both can fire for the same event.

Meta only allows business-initiated messages through **pre-approved templates**. The UI must never offer free-form outbound text. Each notification type stores a Meta template name and language; those templates must already exist in Meta Business Manager before a type is enabled.

---

## Goal

Give ops and loan officers three controls:

1. **Organisation credentials** — Meta phone number id, access token, webhook secrets  
2. **Per-type toggles** — which events send WhatsApp, and which Meta template to use  
3. **Per-person opt-in** — `notifyViaWhatsApp` on client and staff, default **off**

A message is sent only when **all** of these are true:

1. WhatsApp credentials are present (`phone_number_id` and `access_token`)  
2. The notification type is `enabled` and has a `templateName`  
3. The client or staff record has `notifyViaWhatsApp: true`  
4. `mobileNo` is present and can be normalized to E.164 (default country code `263`)

If Meta returns “not a WhatsApp user” (`131026`), the backend clears that person’s opt-in so retries stop. The next GET of the client/staff will show `notifyViaWhatsApp: false`.

There is **no** message-history or inbound-chat API in this pass. Do not build a conversation inbox.

---

## Auth

| Item | Value |
|------|--------|
| Auth | Basic (same as rest of Community App) |
| Tenant | `Fineract-Platform-TenantId` header **or** `tenantIdentifier` query param |
| Read types | `READ_WHATSAPP` |
| Update types | `UPDATE_WHATSAPP` |
| Read credentials | `READ_EXTERNALSERVICECONFIGURATION` (existing) |
| Update credentials | `UPDATE_EXTERNALSERVICECONFIGURATION` (existing) |
| Client / staff flag | existing `CREATE_CLIENT` / `UPDATE_CLIENT` / `CREATE_STAFF` / `UPDATE_STAFF` |

Assign `READ_WHATSAPP` and `UPDATE_WHATSAPP` on **Admin → Roles**. They are new permissions; they are not granted automatically except to users with `ALL_FUNCTIONS`.

Webhook `GET|POST /whatsapp/webhook` is public (Meta callback). Do not put it behind a UI login. Do not call it from the app.

---

## Suggested screens

| Screen | Route suggestion | Who |
|--------|------------------|-----|
| WhatsApp credentials | `#/externalservices/WHATSAPP` or a tab on the existing External Services page | Admin |
| Notification types | `#/whatsapp/notificationtypes` | Admin |
| Client create / edit | existing client form | Loan officer |
| Staff create / edit | existing staff form | Admin |
| Scheduler jobs | existing `#/jobs` | Admin (no new screen) |

The job **Send WhatsApp Messages** appears in the existing scheduler list after migration. Cron default is every 5 minutes. Ops can pause it there like any other job.

---

## 1. Credentials (`WHATSAPP` external service)

Reuse the External Services pattern (`S3`, `SMTP`, `SMS`, `NOTIFICATION`). Add a **WHATSAPP** service name.

| Item | Value |
|------|--------|
| Read | `GET /fineract-provider/api/v1/externalservice/WHATSAPP` |
| Write | `PUT /fineract-provider/api/v1/externalservice/WHATSAPP` |
| Permission | `READ_EXTERNALSERVICECONFIGURATION` / `UPDATE_EXTERNALSERVICECONFIGURATION` |

### GET response

Array of name/value pairs:

```json
[
  { "name": "phone_number_id", "value": "" },
  { "name": "access_token", "value": "XXXX" },
  { "name": "graph_api_base_url", "value": "https://graph.facebook.com" },
  { "name": "graph_api_version", "value": "v21.0" },
  { "name": "webhook_verify_token", "value": "XXXX" },
  { "name": "app_secret", "value": "XXXX" },
  { "name": "default_country_code", "value": "263" }
]
```

Masked on GET (`XXXX`): `access_token`, `app_secret`, `webhook_verify_token`.

**Do not PUT `XXXX` back.** If the user did not change a secret, omit that key. Sending `XXXX` would overwrite the stored token.

### PUT body

Flat map of property name → value. Send only changed keys.

```json
{
  "phone_number_id": "123456789012345",
  "access_token": "EAAB...",
  "graph_api_base_url": "https://graph.facebook.com",
  "graph_api_version": "v21.0",
  "webhook_verify_token": "choose-a-verify-token",
  "app_secret": "meta-app-secret",
  "default_country_code": "263"
}
```

| Property | Required to send | UI control | Notes |
|----------|------------------|------------|--------|
| `phone_number_id` | Yes | Text | From Meta WhatsApp → API Setup |
| `access_token` | Yes | Password | Never display the real value after save |
| `graph_api_base_url` | No | Text | Default `https://graph.facebook.com` |
| `graph_api_version` | No | Text | Default `v21.0` |
| `webhook_verify_token` | For Meta subscribe | Password | Arbitrary string you also enter in Meta |
| `app_secret` | For delivery status | Password | Meta app secret (`X-Hub-Signature-256`) |
| `default_country_code` | Recommended | Text | Digits only, default `263`. Used when `mobileNo` is local (`077…`) |

### Example

```http
GET /fineract-provider/api/v1/externalservice/WHATSAPP
Authorization: Basic <base64(user:password)>
Fineract-Platform-TenantId: intercrest
Accept: application/json
```

```bash
curl -sk -u 'USER:PASSWORD' \
  -H 'Fineract-Platform-TenantId: intercrest' \
  -H 'Content-Type: application/json' \
  -X PUT \
  -d '{"phone_number_id":"123456789012345","access_token":"EAAB...","webhook_verify_token":"mopane-verify","app_secret":"...","default_country_code":"263"}' \
  'https://fineract.mopane.co.zw/fineract-provider/api/v1/externalservice/WHATSAPP'
```

### Webhook URL (read-only help on this screen)

Show this for copy-paste into Meta → WhatsApp → Configuration → Webhook:

```
https://<host>/fineract-provider/api/v1/whatsapp/webhook?tenantIdentifier=<tenant>
```

Example: `https://fineract.mopane.co.zw/fineract-provider/api/v1/whatsapp/webhook?tenantIdentifier=intercrest`

Verify token in Meta must match `webhook_verify_token`. Subscribe to **messages** (covers delivery status; inbound is logged only).

Do not build a “test webhook” button that posts to this URL from the browser.

### Suggested credentials form

- Label: **WhatsApp (Meta Cloud API)**  
- Password fields for the three secrets; empty + placeholder “unchanged” on edit  
- Help: “Messages are not sent until a phone number id and access token are saved, a notification type is enabled with a Meta template, and the client or staff member has opted in.”

---

## 2. Notification types

New admin list. Types are seeded by Flyway. There is **no** create/delete API. Only update `enabled`, `templateName`, `templateLanguage`, and optionally `templateParamKeys`.

| Item | Value |
|------|--------|
| List | `GET /fineract-provider/api/v1/whatsapp/notificationtypes` |
| Filter | `GET /fineract-provider/api/v1/whatsapp/notificationtypes?audience=CLIENT` or `audience=STAFF` |
| One | `GET /fineract-provider/api/v1/whatsapp/notificationtypes/{id}` |
| Update | `PUT /fineract-provider/api/v1/whatsapp/notificationtypes/{id}` |
| Permissions | `READ_WHATSAPP` / `UPDATE_WHATSAPP` |

### List / one response

```json
[
  {
    "id": 1,
    "code": "LOAN_APPROVED",
    "displayName": "Loan Approved",
    "audience": "CLIENT",
    "enabled": false,
    "templateName": null,
    "templateLanguage": "en",
    "templateParamKeys": "FullName,LoanAmount,LoanAccountId",
    "description": "Client notice when a loan is approved"
  }
]
```

| Field | Type | UI |
|-------|------|-----|
| `id` | number | Path id for PUT. Not editable. |
| `code` | string | Stable key. Show as secondary text. Not editable. |
| `displayName` | string | Row title. Not editable. |
| `audience` | `CLIENT` \| `STAFF` | Filter tabs / badge. Not editable. |
| `enabled` | boolean | Toggle. Default `false`. |
| `templateName` | string \| null | Meta template name (exact). Required before enable. |
| `templateLanguage` | string | Meta language code. Default `en`. |
| `templateParamKeys` | string | Comma-separated payload keys, **order = Meta `{{1}}`, `{{2}}`, …** |
| `description` | string | Help under the row. Not editable. |

### PUT body

Only these keys are allowed. Omitted keys keep the stored value.

```json
{
  "enabled": true,
  "templateName": "loan_approved",
  "templateLanguage": "en",
  "templateParamKeys": "FullName,LoanAmount,LoanAccountId"
}
```

| Field | Max length | Notes |
|-------|------------|--------|
| `enabled` | — | Boolean. Do not enable while `templateName` is blank; the server will save it, but nothing will send (`isReadyToSend` requires both). |
| `templateName` | 200 | Exact name from Meta Business Manager. |
| `templateLanguage` | 10 | Usually `en` or `en_US` — must match the approved template language. |
| `templateParamKeys` | 500 | Comma-separated. Prefer leaving the seed value unless the Meta template uses a different body order. |

Success:

```json
{
  "resourceId": 1,
  "changes": {
    "enabled": true,
    "templateName": "loan_approved"
  }
}
```

Unknown id → resource-not-found (`error.msg.whatsapp.notification.type.id.invalid`).  
Unsupported JSON key → standard unsupported-parameter error.

### Enable rule in the form

Block **Enable** until `templateName` is non-blank. Show:

> This type will not send until a Meta template name is set. Create and approve the template in Meta Business Manager first. Body variables must match the parameter keys in order (`{{1}}` = first key).

### Seeded types

All start **disabled** with `templateName` null.

**Client** (`audience: CLIENT`)

| `code` | Display name | Body keys (`{{1}}` …) | When |
|--------|--------------|------------------------|------|
| `LOAN_APPROVED` | Loan Approved | `FullName`, `LoanAmount`, `LoanAccountId` | Loan approved |
| `LOAN_REJECTED` | Loan Rejected | `FullName`, `LoanAccountId` | Loan rejected |
| `LOAN_REPAYMENT` | Loan Repayment | `FullName`, `repaymentAmount`, `LoanAccountId`, `RepaymentDate` | Loan repayment posted |
| `CLIENT_ACTIVATED` | Client Activated | `FullName` | Client activated |
| `CLIENT_REJECTED` | Client Rejected | `FullName` | Client rejected |
| `SAVINGS_ACTIVATED` | Savings Activated | `FullName`, `savingsAccountNo` | Savings activated |
| `SAVINGS_REJECTED` | Savings Rejected | `FullName` | Savings rejected |
| `SAVINGS_DEPOSIT` | Savings Deposit | `FullName`, `depositAmount`, `savingsAccountNo`, `balance` | Savings deposit |
| `SAVINGS_WITHDRAWAL` | Savings Withdrawal | `FullName`, `withdrawAmount`, `savingsAccountNo`, `balance` | Savings withdrawal |

**Staff** (`audience: STAFF`) — body key is `content` (the same in-app notification text)

| `code` | Display name | Event |
|--------|--------------|--------|
| `STAFF_CLIENT_CREATED` | Client Created | Client created |
| `STAFF_CENTER_CREATED` | Center Created | Center created |
| `STAFF_GROUP_CREATED` | Group Created | Group created |
| `STAFF_SAVINGS_DEPOSIT` | Savings Deposit | Savings deposit |
| `STAFF_SHARE_DIVIDEND` | Share Dividend Posted | Share dividend posted |
| `STAFF_FIXED_DEPOSIT_CREATED` | Fixed Deposit Created | Fixed deposit created |
| `STAFF_RECURRING_DEPOSIT_CREATED` | Recurring Deposit Created | Recurring deposit created |
| `STAFF_FIXED_DEPOSIT_APPROVED` | Fixed Deposit Approved | Fixed deposit approved |
| `STAFF_RECURRING_DEPOSIT_APPROVED` | Recurring Deposit Approved | Recurring deposit approved |
| `STAFF_SAVINGS_APPROVED` | Savings Approved | Savings approved |
| `STAFF_SAVINGS_INTEREST` | Savings Interest Posted | Interest posted |
| `STAFF_LOAN_CREATED` | Loan Created | Loan created |
| `STAFF_LOAN_APPROVED` | Loan Approved | Loan approved |
| `STAFF_LOAN_CLOSED` | Loan Closed | Loan closed |
| `STAFF_LOAN_RESCHEDULED` | Loan Rescheduled | Loan rescheduled |
| `STAFF_LOAN_REPAYMENT` | Loan Repayment | Loan repayment |
| `STAFF_LOAN_PRODUCT_CREATED` | Loan Product Created | Loan product created |
| `STAFF_SAVINGS_CREATED` | Savings Created | Savings created |
| `STAFF_SAVINGS_CLOSED` | Savings Closed | Savings closed |
| `STAFF_SHARE_ACCOUNT_CREATED` | Share Account Created | Share account created |
| `STAFF_SHARE_ACCOUNT_APPROVED` | Share Account Approved | Share account approved |

Staff WhatsApp uses the same events as in-app / FCM notifications. One Meta template with a single `{{1}}` body (`content`) is enough for every staff type if you prefer.

### Suggested types UI

- Tabs: **Client** / **Staff** (pass `audience`)  
- Table: display name, code, enabled toggle, template name, language  
- Row expand or edit dialog: template name, language, parameter keys (read-only unless you need to reorder), description  
- Saving enable with empty template name should warn in the form even though the API accepts it

### Example

```bash
curl -sk -u 'USER:PASSWORD' \
  -H 'Fineract-Platform-TenantId: intercrest' \
  'https://fineract.mopane.co.zw/fineract-provider/api/v1/whatsapp/notificationtypes?audience=CLIENT'
```

```bash
curl -sk -u 'USER:PASSWORD' \
  -H 'Fineract-Platform-TenantId: intercrest' \
  -H 'Content-Type: application/json' \
  -X PUT \
  -d '{"enabled":true,"templateName":"loan_approved","templateLanguage":"en"}' \
  'https://fineract.mopane.co.zw/fineract-provider/api/v1/whatsapp/notificationtypes/1'
```

---

## 3. Client opt-in

Add a checkbox on **client create and edit**. Do not add a new client API.

| Field | JSON | Type | Default |
|-------|------|------|---------|
| Notify via WhatsApp | `notifyViaWhatsApp` | boolean | `false` if omitted |

Returned on `GET /clients/{clientId}` (and list rows that include the client payload).

### Create

`POST /fineract-provider/api/v1/clients`

```json
{
  "firstname": "Jane",
  "lastname": "Client",
  "officeId": 1,
  "mobileNo": "0771234567",
  "notifyViaWhatsApp": true
}
```

### Update

`PUT /fineract-provider/api/v1/clients/{clientId}`

```json
{
  "notifyViaWhatsApp": true
}
```

If the parameter is present it must be a boolean (not `null`). Omitted on update keeps the stored value.

### Suggested control

- Label: **Notify via WhatsApp**  
- Checkbox, unchecked by default  
- Place next to **Mobile no**  
- Disable (or warn) when `mobileNo` is blank: without a number nothing is sent  
- Help: “Only sent when this is on, a mobile number is saved, and the matching WhatsApp notification type is enabled. This does not turn off SMS.”

Local numbers such as `077 123-4567` are normalized with `default_country_code` (263 → `263771234567`). International numbers with `+` are kept as digits.

---

## 4. Staff opt-in

Same flag on **staff create and edit**. Same pattern as `isLoanOfficer`.

| Field | JSON | Type | Default |
|-------|------|------|---------|
| Notify via WhatsApp | `notifyViaWhatsApp` | boolean | `false` if omitted |

Returned on `GET /staff/{staffId}` and staff lists.

### Create

`POST /fineract-provider/api/v1/staff`

```json
{
  "firstname": "Ada",
  "lastname": "Officer",
  "officeId": 1,
  "mobileNo": "0771234567",
  "isLoanOfficer": true,
  "notifyViaWhatsApp": true
}
```

### Update

`PUT /fineract-provider/api/v1/staff/{staffId}`

```json
{
  "notifyViaWhatsApp": true
}
```

Staff WhatsApp is sent to the **staff mobile number** of the App User’s linked staff record. Users without a staff record, or staff without `mobileNo`, are skipped.

Place the checkbox next to **Mobile no**. Same warning as clients.

---

## What the UI must not do

- Do not add a compose / free-text WhatsApp send. Meta will reject business-initiated session messages without an approved template.  
- Do not replace or hide SMS campaign screens.  
- Do not call `/whatsapp/webhook` from the UI.  
- Do not expect a list of outbound messages; there is no GET for `m_whatsapp_messages_outbound`.  
- Do not treat `XXXX` from GET credentials as a real secret.  
- Do not invent notification type codes. Only update seeded rows.

---

## Jobs (existing screen)

After Flyway `V5017`, **Admin → Scheduler Jobs** includes:

| Job name | Default cron | Purpose |
|----------|----------------|---------|
| Send WhatsApp Messages | `0 0/5 * 1/1 * ? *` | Flushes `PENDING` outbound rows |

Triggered events also try an immediate send after enqueue. The job is the retry path (including transport failures). No extra UI beyond the existing job list.

---

## Error handling

| Situation | What the UI sees |
|-----------|------------------|
| Missing `READ_WHATSAPP` | Standard 403 on GET types |
| Missing `UPDATE_WHATSAPP` | Standard 403 on PUT types |
| Unknown type id | `error.msg.whatsapp.notification.type.id.invalid` |
| Extra JSON field on PUT type | unsupported parameter |
| `enabled` present but null | validation: parameter cannot be blank |
| Wrong external service name | `error.msg.externalservice.servicename.invalid` |
| Meta send failure | Not returned to the UI. Loan / savings / client commands still succeed. |

Do not fail client create if WhatsApp is opted in but credentials are empty. The flag is stored; messages simply are not sent until configuration is complete.

---

## UI checklist

1. Roles can grant `READ_WHATSAPP` and `UPDATE_WHATSAPP`.  
2. External Services has a WHATSAPP form; secrets are password fields; GET masks are not posted back.  
3. Credentials screen shows the webhook callback URL with `tenantIdentifier`.  
4. Notification types list loads, filters by audience, and updates enable + template name/language.  
5. Enable is blocked in the form until a template name is set.  
6. Client create/edit has `notifyViaWhatsApp`, default off, next to mobile number.  
7. Staff create/edit has the same flag.  
8. Client/staff GET shows the saved boolean.  
9. SMS screens are unchanged.  
10. Scheduler shows **Send WhatsApp Messages**.

---

## Out of scope for this UI pass

- Two-way WhatsApp chat, session replies, media  
- Community-app changes in this backend repo (all work is in `mopane-cbs-ui`)  
- Replacing SMS  
- Committing or displaying the live Meta access token
