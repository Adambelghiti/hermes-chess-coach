import { HttpErrorResponse } from '@angular/common/http';

export interface ApiErrorInfo {
  status: number;
  code: string | null;
  message: string;
  retryAfterSeconds: number | null;
}

function defaultMessage(status: number): string {
  switch (status) {
    case 0:
      return 'The server could not be reached. Check your connection and try again.';
    case 401:
      return 'Your session expired. Connect again with a valid token.';
    case 403:
      return 'You are not allowed to perform this action.';
    case 404:
      return 'The requested resource was not found.';
    case 429:
      return 'Too many requests. Please wait before trying again.';
    case 502:
    case 503:
    case 504:
      return 'The server is temporarily unavailable. Please try again.';
    default:
      return `The request failed (HTTP ${status}).`;
  }
}

function parseRetryAfter(header: string | null): number | null {
  if (!header) return null;

  const seconds = Number(header);
  if (Number.isFinite(seconds) && seconds >= 0) {
    return Math.ceil(seconds);
  }

  const date = Date.parse(header);
  if (!Number.isNaN(date)) {
    return Math.max(0, Math.ceil((date - Date.now()) / 1000));
  }

  return null;
}

/** Normalises Angular's HttpErrorResponse into a stable, user-facing shape. */
export function toApiError(error: unknown): ApiErrorInfo {
  if (!(error instanceof HttpErrorResponse)) {
    return {
      status: 0,
      code: null,
      message: 'An unexpected error occurred.',
      retryAfterSeconds: null,
    };
  }

  const body = error.error;
  let message: string | null = null;
  let code: string | null = null;

  if (typeof body === 'string' && body.trim()) {
    message = body.trim();
  } else if (body && typeof body === 'object') {
    const payload = body as { message?: unknown; code?: unknown };
    if (typeof payload.message === 'string' && payload.message.trim()) {
      message = payload.message.trim();
    }
    if (typeof payload.code === 'string' && payload.code.trim()) {
      code = payload.code.trim();
    }
  }

  return {
    status: error.status,
    code,
    message: message ?? defaultMessage(error.status),
    retryAfterSeconds: parseRetryAfter(error.headers?.get('Retry-After') ?? null),
  };
}

/** Network failures and overload are worth retrying; client errors are not. */
export function isRetryableError(error: unknown): boolean {
  const { status } = toApiError(error);
  return status === 0 || status === 429 || status === 502 || status === 503 || status === 504;
}
