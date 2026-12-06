import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import {
  Archive,
  ArchiveRestore,
  FileText,
  Folder,
  FolderPlus,
  Grid,
  HardDrive,
  History,
  Link2,
  List,
  Plus,
  RefreshCw,
  RotateCw,
  Search,
  Sparkles,
  Star,
  Trash2,
  Upload,
  X,
  ZoomIn,
  ZoomOut,
} from "lucide-react";
import { cn } from "@/lib/utils";
import { Button, IconButton } from "@/components/ui/Button";
import { Select } from "@/components/ui/Controls";
import { Badge, Card, PageHeader, SectionHeader, Tabs } from "@/components/ui/Surface";
import { EmptyState, ErrorState, LoadingState, useToast } from "@/components/feedback/Feedback";
import { useBackendRuntime } from "@/features/runtime/BackendProvider";
import type {
  DocumentReferenceTargetType,
  LibraryDocumentCategory,
  LibraryDocumentDetails,
  LibraryDocumentFolder,
  LibraryDocumentPreviewMetadata,
  LibraryDocumentSummary,
  LibraryStorageOverview,
} from "@/lib/api/client";

type LibraryNavSection =
  | "all"
  | "recent"
  | "starred"
  | "references"
  | "archived"
  | "storage";

type DetailPaneTab = "preview" | "details" | "versions" | "references" | "extraction";

function formatBytes(bytes: number): string {
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`;
  return `${(bytes / (1024 * 1024)).toFixed(2)} MB`;
}

const INPUT_CLASS =
  "w-full h-[var(--control-height-md)] px-3 text-[13px] bg-[var(--bg-elevated)] text-[var(--text-primary)] border border-[var(--border-default)] rounded-[var(--radius-md)] focus:border-[var(--accent)] focus:outline-none";

const TEXTAREA_CLASS =
  "w-full p-2.5 text-[13px] bg-[var(--bg-elevated)] text-[var(--text-primary)] border border-[var(--border-default)] rounded-[var(--radius-md)] focus:border-[var(--accent)] focus:outline-none";

export function DocumentsView() {
  const { apiClient } = useBackendRuntime();
  const { notify } = useToast();
  const fileInputRef = useRef<HTMLInputElement | null>(null);
  const versionInputRef = useRef<HTMLInputElement | null>(null);

  const [section, setSection] = useState<LibraryNavSection>("all");
  const [selectedFolderId, setSelectedFolderId] = useState<string>("");
  const [selectedCategoryId, setSelectedCategoryId] = useState<string>("");
  const [fileExtFilter, setFileExtFilter] = useState<string>("");
  const [searchQuery, setSearchQuery] = useState("");
  const [sortBy, setSortBy] = useState("updatedAt");
  const [viewMode, setViewMode] = useState<"list" | "grid">("list");

  const [documents, setDocuments] = useState<LibraryDocumentSummary[]>([]);
  const [folders, setFolders] = useState<LibraryDocumentFolder[]>([]);
  const [categories, setCategories] = useState<LibraryDocumentCategory[]>([]);
  const [storage, setStorage] = useState<LibraryStorageOverview | null>(null);

  const [selectedId, setSelectedId] = useState<string | null>(null);
  const [details, setDetails] = useState<LibraryDocumentDetails | null>(null);
  const [detailTab, setDetailTab] = useState<DetailPaneTab>("preview");
  const [previewMeta, setPreviewMeta] = useState<LibraryDocumentPreviewMetadata | null>(null);
  const [previewBlobUrl, setPreviewBlobUrl] = useState<string | null>(null);
  const [previewZoom, setPreviewZoom] = useState(1);
  const [previewRotate, setPreviewRotate] = useState(0);
  const [previewTextQuery, setPreviewTextQuery] = useState("");

  const [loading, setLoading] = useState(true);
  const [detailLoading, setDetailLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [dragOver, setDragOver] = useState(false);

  // Duplicate prompt state
  const [duplicatePrompt, setDuplicatePrompt] = useState<{
    file: File;
    existing: LibraryDocumentSummary;
  } | null>(null);

  // Folder create/rename dialog
  const [newFolderName, setNewFolderName] = useState("");
  const [creatingFolder, setCreatingFolder] = useState(false);

  // Metadata edit form state
  const [editName, setEditName] = useState("");
  const [editDesc, setEditDesc] = useState("");
  const [editFolderId, setEditFolderId] = useState("");
  const [editCategoryId, setEditCategoryId] = useState("");
  const [editTags, setEditTags] = useState("");
  const [savingMeta, setSavingMeta] = useState(false);

  // Reference add form
  const [refTargetType, setRefTargetType] = useState<DocumentReferenceTargetType>("TASK");
  const [refTargetId, setRefTargetId] = useState("");

  // Delete confirmation
  const [confirmDeleteDoc, setConfirmDeleteDoc] = useState<LibraryDocumentSummary | null>(null);

  const loadLibrary = useCallback(async () => {
    if (!apiClient?.listLibraryDocuments) {
      setLoading(false);
      return;
    }
    setLoading(true);
    setError(null);
    try {
      const [folderList, catList] = await Promise.all([
        apiClient.listLibraryDocumentFolders?.(false) ?? Promise.resolve([]),
        apiClient.listLibraryDocumentCategories?.() ?? Promise.resolve([]),
      ]);
      setFolders(folderList);
      setCategories(catList);

      if (section === "storage") {
        const st = await apiClient.getLibraryStorageOverview?.();
        if (st) setStorage(st);
      } else if (searchQuery.trim() && section !== "archived") {
        const page = await apiClient.searchLibraryDocuments?.({
          q: searchQuery.trim(),
          categoryId: selectedCategoryId || undefined,
          folderId: selectedFolderId || undefined,
          fileExtension: fileExtFilter || undefined,
          size: 50,
        });
        if (page) setDocuments(page.items);
      } else {
        const page = await apiClient.listLibraryDocuments({
          view: section,
          folderId: selectedFolderId || undefined,
          categoryId: selectedCategoryId || undefined,
          fileExtension: fileExtFilter || undefined,
          query: searchQuery.trim() || undefined,
          sort: sortBy,
          dir: sortBy === "displayName" ? "asc" : "desc",
          size: 50,
        });
        setDocuments(page.items);
      }
    } catch (err) {
      setError(err instanceof Error ? err.message : "Failed to load Documents library.");
    } finally {
      setLoading(false);
    }
  }, [
    apiClient,
    section,
    selectedFolderId,
    selectedCategoryId,
    fileExtFilter,
    searchQuery,
    sortBy,
  ]);

  useEffect(() => {
    void loadLibrary();
  }, [loadLibrary]);

  // Revoke blob URL on change/unmount
  useEffect(() => {
    return () => {
      if (previewBlobUrl) {
        URL.revokeObjectURL(previewBlobUrl);
      }
    };
  }, [previewBlobUrl]);

  const loadDocumentDetails = useCallback(
    async (docId: string, recordAccess: boolean) => {
      if (!apiClient?.getLibraryDocumentDetails) return;
      setDetailLoading(true);
      try {
        const d = await apiClient.getLibraryDocumentDetails(docId, recordAccess);
        setDetails(d);
        setEditName(d.summary.displayName);
        setEditDesc(d.summary.description);
        setEditFolderId(d.summary.folderId ?? "");
        setEditCategoryId(d.summary.categoryId ?? "");
        setEditTags(d.summary.tags.join(", "));
        setPreviewZoom(1);
        setPreviewRotate(0);
        setPreviewTextQuery("");

        const meta = await apiClient.getLibraryDocumentPreview?.(docId);
        setPreviewMeta(meta ?? null);

        if (
          meta &&
          (meta.previewKind === "PDF" || meta.previewKind === "IMAGE") &&
          apiClient.fetchLibraryDocumentBlobUrl
        ) {
          const url = await apiClient.fetchLibraryDocumentBlobUrl(docId);
          setPreviewBlobUrl((prev) => {
            if (prev) URL.revokeObjectURL(prev);
            return url;
          });
        } else {
          setPreviewBlobUrl((prev) => {
            if (prev) URL.revokeObjectURL(prev);
            return null;
          });
        }
      } catch (err) {
        notify({
          title: "Could not load document",
          description: err instanceof Error ? err.message : undefined,
          tone: "error",
        });
      } finally {
        setDetailLoading(false);
      }
    },
    [apiClient, notify]
  );

  const handleSelectDocument = (doc: LibraryDocumentSummary) => {
    setSelectedId(doc.id);
    setDetailTab("preview");
    void loadDocumentDetails(doc.id, true);
  };

  const handleImportFile = async (file: File, allowDuplicate = false) => {
    if (!apiClient?.importLibraryDocument) return;
    try {
      const outcome = await apiClient.importLibraryDocument(file, {
        folderId: selectedFolderId || undefined,
        categoryId: selectedCategoryId || undefined,
        allowDuplicate,
      });
      if (outcome.duplicateDetected && outcome.existingDocument) {
        setDuplicatePrompt({ file, existing: outcome.existingDocument });
        return;
      }
      setDuplicatePrompt(null);
      notify({ title: `Imported "${file.name}"`, tone: "success" });
      await loadLibrary();
      if (outcome.createdDocument) {
        setSelectedId(outcome.createdDocument.summary.id);
        void loadDocumentDetails(outcome.createdDocument.summary.id, false);
      }
    } catch (err) {
      notify({
        title: "Import failed",
        description: err instanceof Error ? err.message : "Unsupported or invalid file.",
        tone: "error",
      });
    }
  };

  const handleCreateFolder = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!newFolderName.trim() || !apiClient?.createLibraryDocumentFolder) return;
    try {
      await apiClient.createLibraryDocumentFolder({ name: newFolderName.trim() });
      setNewFolderName("");
      setCreatingFolder(false);
      notify({ title: "Folder created", tone: "success" });
      await loadLibrary();
    } catch (err) {
      notify({
        title: "Could not create folder",
        description: err instanceof Error ? err.message : undefined,
        tone: "error",
      });
    }
  };

  const handleDeleteFolder = async (folder: LibraryDocumentFolder) => {
    if (!apiClient?.deleteLibraryDocumentFolder) return;
    try {
      await apiClient.deleteLibraryDocumentFolder(folder.id);
      if (selectedFolderId === folder.id) setSelectedFolderId("");
      notify({ title: `Deleted folder "${folder.name}"`, tone: "success" });
      await loadLibrary();
    } catch (err) {
      notify({
        title: "Cannot delete folder",
        description: err instanceof Error ? err.message : undefined,
        tone: "error",
      });
    }
  };

  const handleSaveMetadata = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!details || !apiClient?.updateLibraryDocumentMetadata) return;
    setSavingMeta(true);
    try {
      const tags = editTags
        .split(",")
        .map((t) => t.trim())
        .filter(Boolean);
      const updated = await apiClient.updateLibraryDocumentMetadata(details.summary.id, {
        displayName: editName.trim(),
        description: editDesc,
        folderId: editFolderId || null,
        clearFolder: !editFolderId,
        categoryId: editCategoryId || null,
        clearCategory: !editCategoryId,
        tags,
      });
      setDetails(updated);
      notify({ title: "Document metadata saved", tone: "success" });
      await loadLibrary();
    } catch (err) {
      notify({
        title: "Save failed",
        description: err instanceof Error ? err.message : undefined,
        tone: "error",
      });
    } finally {
      setSavingMeta(false);
    }
  };

  const handleToggleStar = async (doc: LibraryDocumentSummary) => {
    if (!apiClient) return;
    try {
      const updated = doc.starred
        ? await apiClient.unstarLibraryDocument?.(doc.id)
        : await apiClient.starLibraryDocument?.(doc.id);
      if (updated && selectedId === doc.id) setDetails(updated);
      await loadLibrary();
    } catch (err) {
      notify({
        title: "Action failed",
        description: err instanceof Error ? err.message : undefined,
        tone: "error",
      });
    }
  };

  const handleArchiveToggle = async (doc: LibraryDocumentSummary) => {
    if (!apiClient) return;
    try {
      const updated = doc.archivedAt
        ? await apiClient.restoreLibraryDocument?.(doc.id)
        : await apiClient.archiveLibraryDocument?.(doc.id);
      notify({
        title: doc.archivedAt ? "Document restored" : "Document archived",
        tone: "success",
      });
      if (updated && selectedId === doc.id) setDetails(updated);
      await loadLibrary();
    } catch (err) {
      notify({
        title: "Action failed",
        description: err instanceof Error ? err.message : undefined,
        tone: "error",
      });
    }
  };

  const handleDeleteDocument = async () => {
    if (!confirmDeleteDoc || !apiClient?.deleteLibraryDocument) return;
    try {
      await apiClient.deleteLibraryDocument(confirmDeleteDoc.id);
      notify({ title: `Deleted "${confirmDeleteDoc.displayName}"`, tone: "success" });
      if (selectedId === confirmDeleteDoc.id) {
        setSelectedId(null);
        setDetails(null);
      }
      setConfirmDeleteDoc(null);
      await loadLibrary();
    } catch (err) {
      notify({
        title: "Delete failed",
        description: err instanceof Error ? err.message : undefined,
        tone: "error",
      });
    }
  };

  const handleUploadVersion = async (file: File) => {
    if (!details || !apiClient?.uploadLibraryDocumentVersion) return;
    try {
      const updated = await apiClient.uploadLibraryDocumentVersion(
        details.summary.id,
        file,
        "Uploaded new version"
      );
      setDetails(updated);
      notify({ title: "New version uploaded", tone: "success" });
      await loadDocumentDetails(details.summary.id, false);
      await loadLibrary();
    } catch (err) {
      notify({
        title: "Version upload failed",
        description: err instanceof Error ? err.message : undefined,
        tone: "error",
      });
    }
  };

  const handleRestoreVersion = async (versionId: string) => {
    if (!details || !apiClient?.restoreLibraryDocumentVersion) return;
    try {
      const updated = await apiClient.restoreLibraryDocumentVersion(details.summary.id, versionId);
      setDetails(updated);
      notify({ title: "Version restored as current", tone: "success" });
      await loadDocumentDetails(details.summary.id, false);
      await loadLibrary();
    } catch (err) {
      notify({
        title: "Restore failed",
        description: err instanceof Error ? err.message : undefined,
        tone: "error",
      });
    }
  };

  const handleAddReference = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!details || !refTargetId.trim() || !apiClient?.addLibraryDocumentReference) return;
    try {
      await apiClient.addLibraryDocumentReference(
        details.summary.id,
        refTargetType,
        refTargetId.trim()
      );
      setRefTargetId("");
      notify({ title: "Record linked", tone: "success" });
      await loadDocumentDetails(details.summary.id, false);
      await loadLibrary();
    } catch (err) {
      notify({
        title: "Could not link record",
        description: err instanceof Error ? err.message : undefined,
        tone: "error",
      });
    }
  };

  const handleDeleteReference = async (refId: string) => {
    if (!details || !apiClient?.deleteLibraryDocumentReference) return;
    try {
      await apiClient.deleteLibraryDocumentReference(details.summary.id, refId);
      notify({ title: "Link removed", tone: "success" });
      await loadDocumentDetails(details.summary.id, false);
      await loadLibrary();
    } catch (err) {
      notify({
        title: "Could not remove link",
        description: err instanceof Error ? err.message : undefined,
        tone: "error",
      });
    }
  };

  const handleReprocessExtraction = async () => {
    if (!details || !apiClient?.reprocessLibraryDocumentExtraction) return;
    try {
      const updated = await apiClient.reprocessLibraryDocumentExtraction(details.summary.id);
      setDetails(updated);
      notify({ title: "Extraction reprocessed", tone: "success" });
    } catch (err) {
      notify({
        title: "Extraction failed",
        description: err instanceof Error ? err.message : undefined,
        tone: "error",
      });
    }
  };

  const extractedMatches = useMemo(() => {
    const q = previewTextQuery.trim().toLowerCase();
    const text = previewMeta?.extractedText ?? details?.extraction.extractedText ?? "";
    if (!q || !text) return [];
    return text
      .split(/\r?\n/)
      .filter((line) => line.toLowerCase().includes(q))
      .slice(0, 8);
  }, [previewTextQuery, previewMeta, details]);

  return (
    <div
      className="space-y-5"
      onDragOver={(e) => {
        e.preventDefault();
        setDragOver(true);
      }}
      onDragLeave={() => setDragOver(false)}
      onDrop={(e) => {
        e.preventDefault();
        setDragOver(false);
        const file = e.dataTransfer.files?.[0];
        if (file) void handleImportFile(file);
      }}
    >
      <PageHeader
        title="Documents"
        description="Local-first document library with folders, tags, version history, offline previews, and cross-module links."
        badge={<Badge tone="neutral">Offline Vault</Badge>}
        actions={
          <div className="flex items-center gap-2">
            <input
              ref={fileInputRef}
              type="file"
              className="hidden"
              accept=".pdf,.png,.jpg,.jpeg,.webp,.txt"
              onChange={(e) => {
                const file = e.target.files?.[0];
                if (file) void handleImportFile(file);
                e.target.value = "";
              }}
            />
            <Button
              variant="outline"
              size="sm"
              leadingIcon={<RefreshCw size={13} />}
              onClick={() => void loadLibrary()}
            >
              Refresh
            </Button>
            <Button
              variant="primary"
              size="sm"
              leadingIcon={<Upload size={14} />}
              onClick={() => fileInputRef.current?.click()}
            >
              Import Document
            </Button>
          </div>
        }
      />

      {dragOver && (
        <div className="p-4 rounded-[var(--radius-lg)] border-2 border-dashed border-[var(--accent)] bg-[var(--accent-soft)] text-center text-xs font-medium text-[var(--accent)]">
          Drop PDF, PNG, JPEG, WEBP, or TXT file here to import into your local vault
        </div>
      )}

      <div className="grid grid-cols-1 lg:grid-cols-12 gap-5 items-start">
        {/* Left Library Navigation & Folders */}
        <Card padding="sm" className="lg:col-span-3 space-y-4">
          <div className="space-y-1">
            {[
              { id: "all" as const, label: "All Documents", icon: FileText },
              { id: "recent" as const, label: "Recent Documents", icon: History },
              { id: "starred" as const, label: "Starred Documents", icon: Star },
              { id: "references" as const, label: "Linked Records", icon: Link2 },
              { id: "archived" as const, label: "Recently Archived", icon: Archive },
              { id: "storage" as const, label: "Storage Overview", icon: HardDrive },
            ].map((item) => {
              const Icon = item.icon;
              const active = section === item.id && !selectedFolderId;
              return (
                <button
                  key={item.id}
                  type="button"
                  onClick={() => {
                    setSection(item.id);
                    setSelectedFolderId("");
                  }}
                  className={cn(
                    "w-full flex items-center gap-2 px-2.5 py-1.5 rounded-[var(--radius-md)] text-xs font-medium transition-colors",
                    active
                      ? "bg-[var(--bg-active)] text-[var(--text-primary)]"
                      : "text-[var(--text-secondary)] hover:bg-[var(--bg-hover)]"
                  )}
                >
                  <Icon size={14} className={active ? "text-[var(--accent)]" : "text-[var(--text-muted)]"} />
                  <span>{item.label}</span>
                </button>
              );
            })}
          </div>

          <div className="border-t border-[var(--border-subtle)] pt-3 space-y-2">
            <div className="flex items-center justify-between px-1">
              <span className="text-[10px] font-semibold uppercase tracking-wider text-[var(--text-muted)]">
                Folders
              </span>
              <IconButton
                label="New folder"
                size="xs"
                onClick={() => setCreatingFolder((v) => !v)}
              >
                <FolderPlus size={13} />
              </IconButton>
            </div>

            {creatingFolder && (
              <form onSubmit={(e) => void handleCreateFolder(e)} className="flex gap-1.5">
                <input
                  value={newFolderName}
                  onChange={(e) => setNewFolderName(e.target.value)}
                  placeholder="Folder name"
                  aria-label="New folder name"
                  className={cn(INPUT_CLASS, "h-7 text-xs")}
                />
                <Button type="submit" variant="primary" size="xs">
                  Add
                </Button>
              </form>
            )}

            <div className="space-y-0.5">
              {folders.length === 0 ? (
                <p className="px-2 text-[11px] text-[var(--text-muted)]">No folders yet.</p>
              ) : (
                folders.map((f) => (
                  <div
                    key={f.id}
                    className={cn(
                      "group flex items-center justify-between px-2 py-1 rounded-[var(--radius-sm)] text-xs",
                      selectedFolderId === f.id
                        ? "bg-[var(--bg-active)] text-[var(--text-primary)] font-medium"
                        : "text-[var(--text-secondary)] hover:bg-[var(--bg-hover)]"
                    )}
                  >
                    <button
                      type="button"
                      onClick={() => {
                        setSection("all");
                        setSelectedFolderId(f.id);
                      }}
                      className="flex items-center gap-2 min-w-0 flex-1 text-left"
                    >
                      <Folder size={13} className="shrink-0 text-[var(--text-muted)]" />
                      <span className="truncate">{f.name}</span>
                      <span className="text-[10px] text-[var(--text-muted)] font-mono">
                        {f.documentCount}
                      </span>
                    </button>
                    <IconButton
                      label={`Delete folder ${f.name}`}
                      size="xs"
                      onClick={() => void handleDeleteFolder(f)}
                    >
                      <Trash2 size={11} />
                    </IconButton>
                  </div>
                ))
              )}
            </div>
          </div>

          <div className="border-t border-[var(--border-subtle)] pt-3 space-y-1">
            <span className="px-1 text-[10px] font-semibold uppercase tracking-wider text-[var(--text-muted)]">
              Categories
            </span>
            <Select
              aria-label="Filter by category"
              value={selectedCategoryId}
              onChange={(e) => {
                setSection("all");
                setSelectedCategoryId(e.target.value);
              }}
              options={[
                { value: "", label: "All categories" },
                ...categories.map((c) => ({
                  value: c.id,
                  label: `${c.name} (${c.documentCount})`,
                })),
              ]}
            />
          </div>
        </Card>

        {/* Main Workspace + Details */}
        <div className="lg:col-span-9 space-y-4">
          {section === "storage" ? (
            loading ? (
              <Card padding="lg">
                <LoadingState label="Calculating local storage overview..." />
              </Card>
            ) : error ? (
              <ErrorState title="Storage overview unavailable" message={error} onRetry={() => void loadLibrary()} />
            ) : storage ? (
              <div className="space-y-4">
                <div className="grid grid-cols-2 sm:grid-cols-4 gap-3">
                  <Card padding="sm">
                    <p className="text-[11px] text-[var(--text-muted)]">Total Documents</p>
                    <p className="text-xl font-semibold tabular-nums mt-1">{storage.totalDocuments}</p>
                  </Card>
                  <Card padding="sm">
                    <p className="text-[11px] text-[var(--text-muted)]">Storage Consumed</p>
                    <p className="text-xl font-semibold tabular-nums mt-1">
                      {formatBytes(storage.totalStorageBytes)}
                    </p>
                  </Card>
                  <Card padding="sm">
                    <p className="text-[11px] text-[var(--text-muted)]">Starred / Archived</p>
                    <p className="text-xl font-semibold tabular-nums mt-1">
                      {storage.starredDocuments} / {storage.archivedDocuments}
                    </p>
                  </Card>
                  <Card padding="sm">
                    <p className="text-[11px] text-[var(--text-muted)]">Duplicate Groups</p>
                    <p className="text-xl font-semibold tabular-nums mt-1">
                      {storage.duplicateChecksumGroups}
                    </p>
                  </Card>
                </div>

                <Card>
                  <SectionHeader
                    title="Local Vault Location & Scope"
                    meta={storage.logicalStorageLocation}
                  />
                  <p className="text-xs text-[var(--text-secondary)]">{storage.storageScopeNote}</p>
                </Card>

                <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
                  <Card>
                    <SectionHeader title="Storage by File Type" />
                    {storage.byFileType.length === 0 ? (
                      <p className="text-xs text-[var(--text-muted)]">No documents stored yet.</p>
                    ) : (
                      <div className="divide-y divide-[var(--border-subtle)] text-xs">
                        {storage.byFileType.map((t) => (
                          <div key={t.fileExtension} className="py-2 flex items-center justify-between">
                            <span className="font-mono uppercase">{t.fileExtension}</span>
                            <span className="text-[var(--text-secondary)]">
                              {t.documentCount} docs · {formatBytes(t.totalBytes)}
                            </span>
                          </div>
                        ))}
                      </div>
                    )}
                  </Card>
                  <Card>
                    <SectionHeader title="Storage by Category" />
                    {storage.byCategory.length === 0 ? (
                      <p className="text-xs text-[var(--text-muted)]">No categories populated yet.</p>
                    ) : (
                      <div className="divide-y divide-[var(--border-subtle)] text-xs">
                        {storage.byCategory.map((c) => (
                          <div key={c.categoryId} className="py-2 flex items-center justify-between">
                            <span>{c.categoryName}</span>
                            <span className="text-[var(--text-secondary)]">
                              {c.documentCount} docs · {formatBytes(c.totalBytes)}
                            </span>
                          </div>
                        ))}
                      </div>
                    )}
                  </Card>
                </div>
              </div>
            ) : null
          ) : (
            <>
              {/* Search & Toolbar */}
              <div className="flex flex-wrap items-center justify-between gap-2.5">
                <div className="relative flex-1 min-w-[200px]">
                  <Search
                    size={14}
                    aria-hidden="true"
                    className="pointer-events-none absolute left-2.5 top-1/2 -translate-y-1/2 text-[var(--text-muted)]"
                  />
                  <input
                    type="search"
                    value={searchQuery}
                    onChange={(e) => setSearchQuery(e.target.value)}
                    placeholder="Search document names, tags, or extracted text..."
                    aria-label="Search documents"
                    className={cn(INPUT_CLASS, "pl-8")}
                  />
                </div>
                <div className="w-36">
                  <Select
                    aria-label="Filter by file type"
                    value={fileExtFilter}
                    onChange={(e) => setFileExtFilter(e.target.value)}
                    options={[
                      { value: "", label: "All types" },
                      { value: "pdf", label: "PDF" },
                      { value: "png", label: "PNG" },
                      { value: "jpg", label: "JPEG" },
                      { value: "webp", label: "WEBP" },
                      { value: "txt", label: "TXT" },
                    ]}
                  />
                </div>
                <div className="w-40">
                  <Select
                    aria-label="Sort documents"
                    value={sortBy}
                    onChange={(e) => setSortBy(e.target.value)}
                    options={[
                      { value: "updatedAt", label: "Sort: Modified" },
                      { value: "createdAt", label: "Sort: Imported" },
                      { value: "lastAccessedAt", label: "Sort: Recent" },
                      { value: "displayName", label: "Sort: Name" },
                      { value: "fileSizeBytes", label: "Sort: Size" },
                    ]}
                  />
                </div>
                <div className="inline-flex rounded-[var(--radius-md)] border border-[var(--border-default)] bg-[var(--bg-secondary)] p-0.5">
                  <IconButton
                    label="List view"
                    size="xs"
                    variant={viewMode === "list" ? "secondary" : "ghost"}
                    onClick={() => setViewMode("list")}
                  >
                    <List size={14} />
                  </IconButton>
                  <IconButton
                    label="Grid view"
                    size="xs"
                    variant={viewMode === "grid" ? "secondary" : "ghost"}
                    onClick={() => setViewMode("grid")}
                  >
                    <Grid size={14} />
                  </IconButton>
                </div>
              </div>

              {loading ? (
                <Card padding="lg">
                  <LoadingState label="Loading documents..." />
                </Card>
              ) : error ? (
                <ErrorState
                  title="Unable to load documents"
                  message={error}
                  onRetry={() => void loadLibrary()}
                />
              ) : documents.length === 0 ? (
                <Card>
                  <EmptyState
                    icon={<FileText size={18} />}
                    title="No documents found"
                    description="Import a PDF, image, or text file to organize and search it offline."
                    action={
                      <Button
                        variant="primary"
                        size="sm"
                        leadingIcon={<Plus size={14} />}
                        onClick={() => fileInputRef.current?.click()}
                      >
                        Import Document
                      </Button>
                    }
                  />
                </Card>
              ) : (
                <div className="grid grid-cols-1 xl:grid-cols-12 gap-4 items-start">
                  {/* List or Grid */}
                  <div className={cn(details ? "xl:col-span-6" : "xl:col-span-12")}>
                    {viewMode === "grid" ? (
                      <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                        {documents.map((d) => (
                          <Card
                            key={d.id}
                            interactive
                            padding="sm"
                            onClick={() => handleSelectDocument(d)}
                            className={cn(
                              "cursor-pointer space-y-2",
                              selectedId === d.id && "border-[var(--accent)]"
                            )}
                          >
                            <div className="flex items-start justify-between gap-2">
                              <div className="min-w-0">
                                <p className="text-[13px] font-medium truncate">{d.displayName}</p>
                                <p className="text-[11px] text-[var(--text-muted)]">
                                  {d.fileExtension.toUpperCase()} · {formatBytes(d.fileSizeBytes)} · v
                                  {d.currentVersionNumber}
                                </p>
                              </div>
                              <IconButton
                                label={d.starred ? "Unstar document" : "Star document"}
                                size="xs"
                                onClick={(e) => {
                                  e.stopPropagation();
                                  void handleToggleStar(d);
                                }}
                              >
                                <Star
                                  size={13}
                                  className={d.starred ? "fill-amber-400 text-amber-400" : ""}
                                />
                              </IconButton>
                            </div>
                            <div className="flex flex-wrap gap-1">
                              {d.categoryName && <Badge tone="neutral">{d.categoryName}</Badge>}
                              {d.tags.slice(0, 2).map((t) => (
                                <Badge key={t} tone="accent">
                                  #{t}
                                </Badge>
                              ))}
                            </div>
                          </Card>
                        ))}
                      </div>
                    ) : (
                      <Card padding="none" className="divide-y divide-[var(--border-subtle)]">
                        {documents.map((d) => (
                          <div
                            key={d.id}
                            onClick={() => handleSelectDocument(d)}
                            className={cn(
                              "px-3.5 py-2.5 flex items-center justify-between gap-3 cursor-pointer hover:bg-[var(--bg-hover)]",
                              selectedId === d.id && "bg-[var(--bg-active)]"
                            )}
                          >
                            <div className="min-w-0 flex-1">
                              <div className="flex items-center gap-2">
                                <span className="text-[13px] font-medium truncate">
                                  {d.displayName}
                                </span>
                                <Badge tone="neutral">{d.fileExtension.toUpperCase()}</Badge>
                                {d.categoryName && <Badge tone="accent">{d.categoryName}</Badge>}
                              </div>
                              <p className="text-[11px] text-[var(--text-muted)] truncate mt-0.5">
                                {formatBytes(d.fileSizeBytes)} · v{d.currentVersionNumber}
                                {d.folderName ? ` · ${d.folderName}` : ""}
                                {d.tags.length > 0 ? ` · ${d.tags.map((t) => `#${t}`).join(" ")}` : ""}
                              </p>
                            </div>
                            <div className="flex items-center gap-1 shrink-0">
                              <IconButton
                                label={d.starred ? "Unstar document" : "Star document"}
                                size="xs"
                                onClick={(e) => {
                                  e.stopPropagation();
                                  void handleToggleStar(d);
                                }}
                              >
                                <Star
                                  size={13}
                                  className={d.starred ? "fill-amber-400 text-amber-400" : ""}
                                />
                              </IconButton>
                              <IconButton
                                label={d.archivedAt ? "Restore document" : "Archive document"}
                                size="xs"
                                onClick={(e) => {
                                  e.stopPropagation();
                                  void handleArchiveToggle(d);
                                }}
                              >
                                {d.archivedAt ? <ArchiveRestore size={13} /> : <Archive size={13} />}
                              </IconButton>
                            </div>
                          </div>
                        ))}
                      </Card>
                    )}
                  </div>

                  {/* Details & Preview Panel */}
                  {details && (
                    <Card padding="md" className="xl:col-span-6 space-y-4">
                      <div className="flex items-start justify-between gap-2">
                        <div className="min-w-0">
                          <h2 className="text-[15px] font-semibold truncate">
                            {details.summary.displayName}
                          </h2>
                          <p className="text-xs text-[var(--text-muted)]">
                            {details.summary.originalFilename} ·{" "}
                            {formatBytes(details.summary.fileSizeBytes)} · v
                            {details.summary.currentVersionNumber}
                          </p>
                        </div>
                        <div className="flex items-center gap-1">
                          <IconButton
                            label={details.summary.starred ? "Unstar" : "Star"}
                            size="xs"
                            onClick={() => void handleToggleStar(details.summary)}
                          >
                            <Star
                              size={14}
                              className={
                                details.summary.starred ? "fill-amber-400 text-amber-400" : ""
                              }
                            />
                          </IconButton>
                          <IconButton
                            label="Delete document"
                            size="xs"
                            onClick={() => setConfirmDeleteDoc(details.summary)}
                          >
                            <Trash2 size={14} />
                          </IconButton>
                          <IconButton
                            label="Close details"
                            size="xs"
                            onClick={() => {
                              setSelectedId(null);
                              setDetails(null);
                            }}
                          >
                            <X size={14} />
                          </IconButton>
                        </div>
                      </div>

                      <Tabs
                        activeId={detailTab}
                        onChange={(id) => setDetailTab(id as DetailPaneTab)}
                        items={[
                          { id: "preview", label: "Preview" },
                          { id: "details", label: "Details" },
                          { id: "versions", label: "Versions", badge: String(details.versions.length) },
                          { id: "references", label: "Links", badge: String(details.references.length) },
                          { id: "extraction", label: "Text" },
                        ]}
                      />

                      {detailLoading ? (
                        <LoadingState label="Loading preview..." />
                      ) : detailTab === "preview" && previewMeta ? (
                        <div className="space-y-3">
                          {previewMeta.previewKind === "IMAGE" && previewBlobUrl ? (
                            <div className="space-y-2">
                              <div className="flex items-center gap-1.5">
                                <Button
                                  size="xs"
                                  variant="outline"
                                  leadingIcon={<ZoomIn size={12} />}
                                  onClick={() => setPreviewZoom((z) => Math.min(3, z + 0.25))}
                                >
                                  Zoom In
                                </Button>
                                <Button
                                  size="xs"
                                  variant="outline"
                                  leadingIcon={<ZoomOut size={12} />}
                                  onClick={() => setPreviewZoom((z) => Math.max(0.5, z - 0.25))}
                                >
                                  Zoom Out
                                </Button>
                                <Button
                                  size="xs"
                                  variant="outline"
                                  leadingIcon={<RotateCw size={12} />}
                                  onClick={() => setPreviewRotate((r) => (r + 90) % 360)}
                                >
                                  Rotate
                                </Button>
                                <Button
                                  size="xs"
                                  variant="ghost"
                                  onClick={() => {
                                    setPreviewZoom(1);
                                    setPreviewRotate(0);
                                  }}
                                >
                                  Reset
                                </Button>
                              </div>
                              <div className="overflow-auto max-h-[340px] rounded-[var(--radius-md)] border border-[var(--border-subtle)] bg-[var(--bg-secondary)] p-3 flex items-center justify-center">
                                <img
                                  src={previewBlobUrl}
                                  alt={previewMeta.displayName}
                                  style={{
                                    transform: `scale(${previewZoom}) rotate(${previewRotate}deg)`,
                                  }}
                                  className="max-w-full max-h-[300px] object-contain transition-transform"
                                />
                              </div>
                            </div>
                          ) : previewMeta.previewKind === "PDF" && previewBlobUrl ? (
                            <div className="space-y-2">
                              <div className="flex items-center justify-between gap-2">
                                <span className="text-xs text-[var(--text-muted)]">
                                  {previewMeta.pageCount ? `${previewMeta.pageCount} pages` : "PDF Document"}
                                </span>
                                <input
                                  type="search"
                                  value={previewTextQuery}
                                  onChange={(e) => setPreviewTextQuery(e.target.value)}
                                  placeholder="Search extracted PDF text..."
                                  aria-label="Search extracted PDF text"
                                  className={cn(INPUT_CLASS, "h-7 text-xs max-w-[210px]")}
                                />
                              </div>
                              {extractedMatches.length > 0 && (
                                <div className="p-2 rounded bg-[var(--bg-secondary)] text-[11px] space-y-1 max-h-24 overflow-y-auto">
                                  {extractedMatches.map((m, idx) => (
                                    <p key={idx} className="truncate text-[var(--text-secondary)]">
                                      {m}
                                    </p>
                                  ))}
                                </div>
                              )}
                              <iframe
                                title={previewMeta.displayName}
                                src={previewBlobUrl}
                                className="w-full h-[320px] rounded-[var(--radius-md)] border border-[var(--border-subtle)]"
                              />
                            </div>
                          ) : previewMeta.previewKind === "TEXT" ? (
                            <pre className="p-3 rounded-[var(--radius-md)] bg-[var(--bg-secondary)] border border-[var(--border-subtle)] text-xs font-mono whitespace-pre-wrap max-h-[340px] overflow-y-auto">
                              {previewMeta.textContent ?? ""}
                            </pre>
                          ) : (
                            <div className="p-4 rounded-[var(--radius-md)] bg-[var(--bg-secondary)] text-xs space-y-1">
                              <p className="font-medium">Preview unavailable for this format</p>
                              <p className="text-[var(--text-muted)]">
                                Format: {previewMeta.mimeType} · Size:{" "}
                                {formatBytes(previewMeta.fileSizeBytes)}
                              </p>
                            </div>
                          )}
                        </div>
                      ) : detailTab === "details" ? (
                        <form onSubmit={(e) => void handleSaveMetadata(e)} className="space-y-3 text-xs">
                          <label className="block space-y-1">
                            <span className="font-medium text-[var(--text-secondary)]">Display Name</span>
                            <input
                              required
                              value={editName}
                              onChange={(e) => setEditName(e.target.value)}
                              className={INPUT_CLASS}
                            />
                          </label>
                          <label className="block space-y-1">
                            <span className="font-medium text-[var(--text-secondary)]">Description</span>
                            <textarea
                              rows={2}
                              value={editDesc}
                              onChange={(e) => setEditDesc(e.target.value)}
                              className={TEXTAREA_CLASS}
                            />
                          </label>
                          <div className="grid grid-cols-2 gap-2.5">
                            <label className="block space-y-1">
                              <span className="font-medium text-[var(--text-secondary)]">Folder</span>
                              <Select
                                value={editFolderId}
                                onChange={(e) => setEditFolderId(e.target.value)}
                                options={[
                                  { value: "", label: "No folder" },
                                  ...folders.map((f) => ({ value: f.id, label: f.name })),
                                ]}
                              />
                            </label>
                            <label className="block space-y-1">
                              <span className="font-medium text-[var(--text-secondary)]">Category</span>
                              <Select
                                value={editCategoryId}
                                onChange={(e) => setEditCategoryId(e.target.value)}
                                options={[
                                  { value: "", label: "Uncategorized" },
                                  ...categories.map((c) => ({ value: c.id, label: c.name })),
                                ]}
                              />
                            </label>
                          </div>
                          <label className="block space-y-1">
                            <span className="font-medium text-[var(--text-secondary)]">
                              Tags (comma-separated)
                            </span>
                            <input
                              value={editTags}
                              onChange={(e) => setEditTags(e.target.value)}
                              placeholder="tax, 2026, receipt"
                              className={INPUT_CLASS}
                            />
                          </label>
                          <div className="p-2.5 rounded bg-[var(--bg-secondary)] text-[11px] text-[var(--text-muted)] space-y-0.5">
                            <p>MIME: {details.summary.mimeType}</p>
                            <p className="font-mono break-all">
                              SHA-256: {details.summary.sha256Checksum}
                            </p>
                            <p>Source: {details.summary.sourceType}</p>
                          </div>
                          <div className="flex justify-end">
                            <Button type="submit" variant="primary" size="sm" disabled={savingMeta}>
                              {savingMeta ? "Saving..." : "Save Metadata"}
                            </Button>
                          </div>
                        </form>
                      ) : detailTab === "versions" ? (
                        <div className="space-y-3 text-xs">
                          <input
                            ref={versionInputRef}
                            type="file"
                            className="hidden"
                            accept=".pdf,.png,.jpg,.jpeg,.webp,.txt"
                            onChange={(e) => {
                              const file = e.target.files?.[0];
                              if (file) void handleUploadVersion(file);
                              e.target.value = "";
                            }}
                          />
                          <div className="flex justify-between items-center">
                            <span className="text-[var(--text-secondary)]">
                              Immutable version history
                            </span>
                            <Button
                              size="xs"
                              variant="outline"
                              leadingIcon={<Upload size={12} />}
                              onClick={() => versionInputRef.current?.click()}
                            >
                              Upload New Version
                            </Button>
                          </div>
                          <div className="divide-y divide-[var(--border-subtle)]">
                            {details.versions.map((v) => (
                              <div key={v.id} className="py-2 flex items-center justify-between gap-2">
                                <div className="min-w-0">
                                  <div className="flex items-center gap-1.5">
                                    <span className="font-medium">v{v.versionNumber}</span>
                                    {v.current && <Badge tone="success">Current</Badge>}
                                    <span className="text-[var(--text-muted)] truncate">
                                      {v.originalFilename}
                                    </span>
                                  </div>
                                  <p className="text-[11px] text-[var(--text-muted)]">
                                    {formatBytes(v.fileSizeBytes)} · {v.createdAt.slice(0, 10)}
                                    {v.changeNote ? ` · ${v.changeNote}` : ""}
                                  </p>
                                </div>
                                {!v.current && (
                                  <Button
                                    size="xs"
                                    variant="ghost"
                                    onClick={() => void handleRestoreVersion(v.id)}
                                  >
                                    Restore
                                  </Button>
                                )}
                              </div>
                            ))}
                          </div>
                        </div>
                      ) : detailTab === "references" ? (
                        <div className="space-y-3 text-xs">
                          <form onSubmit={(e) => void handleAddReference(e)} className="flex gap-2">
                            <div className="w-40">
                              <Select
                                aria-label="Reference target type"
                                value={refTargetType}
                                onChange={(e) =>
                                  setRefTargetType(e.target.value as DocumentReferenceTargetType)
                                }
                                options={[
                                  { value: "TASK", label: "Task" },
                                  { value: "COMMITMENT", label: "Commitment" },
                                  { value: "BILL", label: "Bill" },
                                  { value: "SUBSCRIPTION", label: "Subscription" },
                                  { value: "INSURANCE", label: "Insurance" },
                                  { value: "WARRANTY", label: "Warranty" },
                                  { value: "EXPIRING_DOCUMENT", label: "Expiring Doc" },
                                  { value: "INBOX_ITEM", label: "Inbox Item" },
                                ]}
                              />
                            </div>
                            <input
                              value={refTargetId}
                              onChange={(e) => setRefTargetId(e.target.value)}
                              placeholder="Target record ID"
                              aria-label="Target record ID"
                              className={INPUT_CLASS}
                            />
                            <Button type="submit" size="sm" variant="outline">
                              Link
                            </Button>
                          </form>
                          {details.references.length === 0 ? (
                            <p className="text-[var(--text-muted)]">No linked records yet.</p>
                          ) : (
                            <div className="divide-y divide-[var(--border-subtle)]">
                              {details.references.map((r) => (
                                <div key={r.id} className="py-2 flex items-center justify-between">
                                  <div>
                                    <Badge tone="neutral">{r.targetType}</Badge>{" "}
                                    <span className="font-medium">{r.targetLabel || r.targetId}</span>
                                  </div>
                                  <IconButton
                                    label="Unlink record"
                                    size="xs"
                                    onClick={() => void handleDeleteReference(r.id)}
                                  >
                                    <Trash2 size={12} />
                                  </IconButton>
                                </div>
                              ))}
                            </div>
                          )}
                        </div>
                      ) : (
                        <div className="space-y-3 text-xs">
                          <div className="flex items-center justify-between">
                            <div className="flex items-center gap-2">
                              <Badge tone="info">{details.extraction.status}</Badge>
                              <span className="text-[var(--text-muted)]">
                                Method: {details.extraction.method}
                              </span>
                            </div>
                            <Button
                              size="xs"
                              variant="outline"
                              leadingIcon={<Sparkles size={12} />}
                              onClick={() => void handleReprocessExtraction()}
                            >
                              Reprocess
                            </Button>
                          </div>
                          {details.extraction.extractedText ? (
                            <pre className="p-3 rounded bg-[var(--bg-secondary)] border border-[var(--border-subtle)] whitespace-pre-wrap max-h-[280px] overflow-y-auto font-mono text-[11px]">
                              {details.extraction.extractedText}
                            </pre>
                          ) : (
                            <p className="text-[var(--text-muted)]">
                              {details.extraction.errorMessage || "No extracted text available."}
                            </p>
                          )}
                        </div>
                      )}
                    </Card>
                  )}
                </div>
              )}
            </>
          )}
        </div>
      </div>

      {/* Duplicate Detection Dialog */}
      {duplicatePrompt && (
        <div
          role="dialog"
          aria-modal="true"
          aria-label="Duplicate document detected"
          className="fixed inset-0 z-50 flex items-center justify-center bg-black/45 p-4"
        >
          <Card padding="lg" className="max-w-md w-full space-y-3">
            <h2 className="text-[15px] font-semibold">Duplicate Content Detected</h2>
            <p className="text-xs text-[var(--text-secondary)]">
              A document with the same SHA-256 checksum already exists:{" "}
              <strong>{duplicatePrompt.existing.displayName}</strong>.
            </p>
            <div className="flex justify-end gap-2">
              <Button variant="ghost" size="sm" onClick={() => setDuplicatePrompt(null)}>
                Cancel
              </Button>
              <Button
                variant="primary"
                size="sm"
                onClick={() => void handleImportFile(duplicatePrompt.file, true)}
              >
                Import Separate Entry
              </Button>
            </div>
          </Card>
        </div>
      )}

      {/* Delete Confirmation Dialog */}
      {confirmDeleteDoc && (
        <div
          role="dialog"
          aria-modal="true"
          aria-label="Confirm document deletion"
          className="fixed inset-0 z-50 flex items-center justify-center bg-black/45 p-4"
        >
          <Card padding="lg" className="max-w-md w-full space-y-3">
            <h2 className="text-[15px] font-semibold">Delete Document</h2>
            <p className="text-xs text-[var(--text-secondary)]">
              Permanently delete <strong>{confirmDeleteDoc.displayName}</strong> and its version
              history? Unreferenced vault blobs will be removed.
            </p>
            <div className="flex justify-end gap-2">
              <Button variant="ghost" size="sm" onClick={() => setConfirmDeleteDoc(null)}>
                Cancel
              </Button>
              <Button variant="danger" size="sm" onClick={() => void handleDeleteDocument()}>
                Delete
              </Button>
            </div>
          </Card>
        </div>
      )}
    </div>
  );
}
