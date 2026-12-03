# Reservation API

Version 1.0, frozen on 2026-12-03.

This document is the contract between the service and its clients. The OpenAPI
description in [`contract/openapi.yaml`](../contract/openapi.yaml) mirrors it. Change
the contract only through a pull request that updates both files and every affected
client.

Implementation status: all four reservation endpoints are implemented end to end.
`GET /health` is public. Creating a reservation returns `201` or the documented `400`,
`409` and `422` errors; reading one returns `200` or `404`; the day listing follows the
frozen window, ordering and pagination rules below; and cancelling returns `204` or
`404`.

## Base URL

The service listens on `http://localhost:8080` by default. All paths are relative to
the base URL. Request and response bodies use `application/json; charset=utf-8`.

## Authentication

Every reservation endpoint requires a static bearer token:

```
Authorization: Bearer <token>
```

The token is configured on the server through `API_TOKEN`. A missing, malformed or
wrong token produces `401` with the error body described below. `GET /health` is
public.

## Timestamps

- All timestamps are ISO 8601 / RFC 3339 values with an explicit offset.
- Requests may use any offset and higher precision. The service normalizes to UTC
  and truncates (rounds down) to whole microseconds before validation and storage.
- Responses always use UTC with the `Z` designator, for example
  `2026-12-03T09:00:00Z`.
- Response timestamps never carry more than six fractional digits. Trailing zeros
  are omitted. For example, an input of `2026-12-03T09:00:00.123456789Z` is stored
  and returned as `2026-12-03T09:00:00.123456Z`.
- A reservation covers the half-open interval `[startsAt, endsAt)`. The start is
  included, the end is excluded. Two reservations that only touch at a boundary do
  not overlap.

## Pagination

List endpoints accept:

| Parameter | Default | Limits |
| --------- | ------- | ------ |
| `limit`   | 20      | 1 to 100 |
| `offset`  | 0       | 0 or greater |

Values outside these ranges produce `400 invalid_request`. Responses always include
the effective `limit` and `offset`.

## Error model

Every error response, including authentication and routing failures, uses the same
shape:

```json
{
  "error": {
    "code": "validation_failed",
    "message": "One or more fields are invalid",
    "details": [
      {
        "field": "endsAt",
        "issue": "invalid_range",
        "message": "endsAt must be after startsAt"
      }
    ]
  }
}
```

- `code` is a stable machine-readable identifier.
- `message` is a human-readable summary.
- `details` is always present. It is empty when there is nothing field-specific.

### Status codes

| Status | When |
| ------ | ---- |
| 200 | Successful read |
| 201 | Reservation created |
| 204 | Reservation cancelled, no body |
| 400 | Syntactically invalid request: malformed JSON, bad parameter format, unknown or blank fields, reversed interval |
| 401 | Missing or invalid bearer token |
| 404 | The reservation or route does not exist |
| 409 | The requested period overlaps an active reservation for the same resource |
| 422 | The request is well-formed but cannot be accepted: start in the past, duration above the limit |
| 500 | Unexpected server failure |

### Error codes

| Code | Status | Meaning |
| ---- | ------ | ------- |
| `validation_failed` | 400 | One or more fields failed validation |
| `invalid_request` | 400 | Body or query parameters could not be parsed |
| `unauthorized` | 401 | Bearer token missing or invalid |
| `not_found` | 404 | Reservation or route not found |
| `time_conflict` | 409 | Active reservation overlaps the requested interval |
| `unprocessable` | 422 | Valid request rejected by a business rule |
| `internal_error` | 500 | Unexpected server failure |

## Reservation object

```json
{
  "id": "6f0f0f0f-1111-2222-3333-444455556666",
  "resourceId": "room-a",
  "owner": "alice",
  "purpose": "Sprint planning",
  "startsAt": "2026-12-03T09:00:00Z",
  "endsAt": "2026-12-03T10:00:00Z",
  "status": "ACTIVE",
  "createdAt": "2026-12-01T12:00:00Z"
}
```

`status` is `ACTIVE` or `CANCELLED`. Cancelled reservations are kept for history and
are returned by `GET /reservations/{id}`.

## Endpoints

### GET /health

Public liveness check. No authentication.

Response `200`:

```json
{ "status": "ok" }
```

### POST /reservations

Creates a reservation.

Request body:

```json
{
  "resourceId": "room-a",
  "owner": "alice",
  "purpose": "Sprint planning",
  "startsAt": "2026-12-03T09:00:00Z",
  "endsAt": "2026-12-03T10:00:00Z"
}
```

All five fields are required. Rules:

- `resourceId`, `owner` and `purpose` must not be blank.
- `owner` is at most 100 characters; `purpose` is at most 500 characters.
- `endsAt` must be after `startsAt`, otherwise `400 invalid_range`.
- `startsAt` must be in the future, otherwise `422 start_in_past`.
- The interval may last at most 8 hours, otherwise `422 duration_exceeded`.
- An active reservation for the same resource may not overlap the interval,
  otherwise `409 time_conflict`.

Response `201` with the created reservation and a `Location: /reservations/{id}`
header.

Errors: `400`, `401`, `409`, `422`, `500`.

### GET /reservations

Lists active reservations for one resource on one UTC day.

Query parameters:

| Name | Required | Description |
| ---- | -------- | ----------- |
| `resourceId` | yes | Resource identifier |
| `date` | yes | UTC day in `yyyy-mm-dd` format |
| `limit` | no | Page size, default 20, maximum 100 |
| `offset` | no | Page offset, default 0 |

The day covers `[date T00:00:00Z, next day T00:00:00Z)`. A reservation is included
when its interval overlaps that window, even if it starts before or ends after the
day. Cancelled reservations are excluded. Results are ordered by `startsAt`
ascending, then by `id` ascending.

Response `200`:

```json
{
  "items": [
    {
      "id": "6f0f0f0f-1111-2222-3333-444455556666",
      "resourceId": "room-a",
      "owner": "alice",
      "purpose": "Sprint planning",
      "startsAt": "2026-12-03T09:00:00Z",
      "endsAt": "2026-12-03T10:00:00Z",
      "status": "ACTIVE",
      "createdAt": "2026-12-01T12:00:00Z"
    }
  ],
  "limit": 20,
  "offset": 0
}
```

An empty result is `200` with `"items": []`.

Errors: `400`, `401`, `500`.

### GET /reservations/{id}

Returns one reservation, including cancelled ones.

The `{id}` path parameter must be a UUID. A value of the wrong shape returns
`400 validation_failed` with an `id` / `invalid_format` detail.

Response `200` with the reservation object.

Errors: `400`, `401`, `404`, `500`.

### DELETE /reservations/{id}

Cancels a reservation. The operation is idempotent: cancelling an already cancelled
reservation returns `204` again. The reservation is not deleted.

The `{id}` path parameter must be a UUID. A value of the wrong shape returns
`400 validation_failed` with an `id` / `invalid_format` detail.

Response `204`, no body.

Errors: `400`, `401`, `404`, `500`.
