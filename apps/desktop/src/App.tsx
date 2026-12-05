import {
  BackendProvider,
  useBackendRuntime,
  type BackendRuntimeState,
} from "@/features/runtime/BackendProvider";
import type { BackendTransport } from "@/lib/tauri/backend";
import type { SystemApiClient } from "@/lib/api/client";

function RuntimeShell({ runtime }: { runtime: BackendRuntimeState }) {
  if (runtime.phase === "starting" || runtime.phase === "verifying") {
    return (
      <main className="min-h-screen bg-slate-950 text-slate-100 flex items-center justify-center p-8">
        <section className="max-w-md w-full rounded-xl border border-slate-800 bg-slate-900/70 p-6 space-y-3 text-center">
          <p className="text-xs uppercase tracking-widest text-sky-400">DayFlow Zero</p>
          <h1 className="text-xl font-semibold">
            {runtime.phase === "starting"
              ? "Starting local engine..."
              : "Verifying local security & database..."}
          </h1>
          <p className="text-sm text-slate-400">
            Initializing local SQLite storage and loopback session handshake.
          </p>
        </section>
      </main>
    );
  }

  if (runtime.phase === "disconnected") {
    return (
      <main className="min-h-screen bg-slate-950 text-slate-100 flex items-center justify-center p-8">
        <section className="max-w-md w-full rounded-xl border border-amber-500/40 bg-slate-900/80 p-6 space-y-4">
          <p className="text-xs uppercase tracking-widest text-amber-400">Reconnecting</p>
          <h1 className="text-xl font-semibold">Local backend disconnected</h1>
          <p className="text-sm text-slate-300">
            {runtime.errorMessage ?? "Attempting automatic recovery..."}
          </p>
          <button
            type="button"
            onClick={() => void runtime.restart()}
            className="px-4 py-2 text-sm font-medium rounded-lg bg-amber-500 text-slate-950 hover:bg-amber-400 transition"
          >
            Restart Now
          </button>
        </section>
      </main>
    );
  }

  if (runtime.phase === "failed") {
    return (
      <main className="min-h-screen bg-slate-950 text-slate-100 flex items-center justify-center p-8">
        <section className="max-w-md w-full rounded-xl border border-rose-500/40 bg-slate-900/80 p-6 space-y-4">
          <p className="text-xs uppercase tracking-widest text-rose-400">Startup Error</p>
          <h1 className="text-xl font-semibold">Local engine unavailable</h1>
          <p className="text-sm text-slate-300">
            {runtime.errorMessage ?? "Could not connect to the local backend."}
          </p>
          <button
            type="button"
            onClick={() => void runtime.restart()}
            className="px-4 py-2 text-sm font-medium rounded-lg bg-sky-500 text-slate-950 hover:bg-sky-400 transition"
          >
            Retry Startup
          </button>
        </section>
      </main>
    );
  }

  return (
    <main className="min-h-screen bg-slate-950 text-slate-100 flex items-center justify-center p-8">
      <section className="max-w-xl w-full rounded-xl border border-emerald-500/30 bg-slate-900/80 p-6 space-y-5">
        <div className="flex items-center justify-between">
          <div>
            <p className="text-xs uppercase tracking-widest text-emerald-400">
              Local-First Runtime Ready
            </p>
            <h1 className="text-2xl font-semibold tracking-tight">DayFlow Zero</h1>
          </div>
          <span className="inline-flex items-center gap-2 rounded-full bg-emerald-500/15 px-3 py-1 text-xs font-medium text-emerald-300">
            <span className="h-2 w-2 rounded-full bg-emerald-400" />
            Offline Ready
          </span>
        </div>

        <dl className="grid grid-cols-2 gap-3 text-sm">
          <div className="rounded-lg border border-slate-800 bg-slate-950/60 p-3">
            <dt className="text-xs text-slate-400">Engine Version</dt>
            <dd className="font-mono text-slate-100">{runtime.health?.version ?? "—"}</dd>
          </div>
          <div className="rounded-lg border border-slate-800 bg-slate-950/60 p-3">
            <dt className="text-xs text-slate-400">SQLite Schema</dt>
            <dd className="font-mono text-slate-100">
              v{runtime.health?.dbSchemaVersion ?? "—"}
            </dd>
          </div>
          <div className="rounded-lg border border-slate-800 bg-slate-950/60 p-3">
            <dt className="text-xs text-slate-400">Database Size</dt>
            <dd className="font-mono text-slate-100">
              {runtime.diagnostics
                ? `${Math.round(runtime.diagnostics.dbSizeBytes / 1024)} KB`
                : "—"}
            </dd>
          </div>
          <div className="rounded-lg border border-slate-800 bg-slate-950/60 p-3">
            <dt className="text-xs text-slate-400">Local AI (Ollama)</dt>
            <dd className="font-mono text-slate-100">
              {runtime.diagnostics?.ollamaEnabled ? "Enabled" : "Disabled (Default)"}
            </dd>
          </div>
        </dl>

        {runtime.diagnostics && (
          <div className="rounded-lg border border-slate-800 bg-slate-950/60 p-3 text-xs text-slate-400">
            <span className="font-medium text-slate-300">Data Directory: </span>
            <span className="font-mono break-all">{runtime.diagnostics.dataDir}</span>
          </div>
        )}
      </section>
    </main>
  );
}

function ConnectedApp() {
  const runtime = useBackendRuntime();
  return <RuntimeShell runtime={runtime} />;
}

export interface AppProps {
  transport?: BackendTransport;
  clientFactory?: (baseUrl: string, token: string) => SystemApiClient;
}

export default function App({ transport, clientFactory }: AppProps = {}) {
  return (
    <BackendProvider transport={transport} clientFactory={clientFactory}>
      <ConnectedApp />
    </BackendProvider>
  );
}
