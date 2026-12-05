export interface HealthResponse {
  status: "UP";
  version: string;
  dbSchemaVersion: string;
  uptimeMs: number;
}

export interface DiagnosticsResponse {
  dataDir: string;
  dbSizeBytes: number;
  vaultSizeBytes: number;
  tesseractAvailable: boolean;
  tesseractVersion: string | null;
  ollamaEnabled: boolean;
  ollamaReachable: boolean;
}

export interface ApiErrorPayload {
  code: string;
  title: string;
  status: number;
  detail?: string;
  timestamp?: string;
}

export class BackendApiError extends Error {
  readonly code: string;
  readonly status: number;

  constructor(payload: ApiErrorPayload) {
    super(payload.detail ?? payload.title);
    this.name = "BackendApiError";
    this.code = payload.code;
    this.status = payload.status;
  }
}

export interface SystemApiClient {
  getHealth(): Promise<HealthResponse>;
  getDiagnostics(): Promise<DiagnosticsResponse>;
}

/**
 * Authenticated loopback HTTP/JSON client.
 * Never logs the session token and never places tokens in URL query parameters.
 */
export function createSystemApiClient(baseUrl: string, token: string): SystemApiClient {
  const normalizedBase = baseUrl.replace(/\/+$/, "");

  async function requestJson<T>(path: string, init?: RequestInit): Promise<T> {
    const response = await fetch(`${normalizedBase}${path}`, {
      ...init,
      headers: {
        Accept: "application/json",
        "X-DayFlow-Token": token,
        ...(init?.headers ?? {}),
      },
      credentials: "omit",
    });

    if (!response.ok) {
      let payload: ApiErrorPayload = {
        code: "HTTP_ERROR",
        title: `Request failed with status ${response.status}`,
        status: response.status,
      };
      try {
        payload = (await response.json()) as ApiErrorPayload;
      } catch {
        // Fallback to default error payload
      }
      throw new BackendApiError(payload);
    }

    return (await response.json()) as T;
  }

  return {
    getHealth: () => requestJson<HealthResponse>("/api/v1/system/health"),
    getDiagnostics: () => requestJson<DiagnosticsResponse>("/api/v1/system/diagnostics"),
  };
}
