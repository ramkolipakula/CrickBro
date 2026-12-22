"""Thread-safe multi-slot model registry, unified integrity verification, and atomic rollback."""

from __future__ import annotations

import hashlib
import json
import os
import re
import tempfile
import threading
import time
from dataclasses import dataclass
from datetime import datetime, timezone
from pathlib import Path
from typing import Any

from crickbro_ml.train_bowling_imitation import (
    BOWLING_FEATURE_SCHEMA_VERSION as BI_SCHEMA_VERSION,
    verify_bowling_imitation_bundle,
)
from crickbro_ml.train_bowling_outcome import (
    BOWLING_OUTCOME_FEATURE_SCHEMA_VERSION as BO_SCHEMA_VERSION,
    verify_bowling_outcome_bundle,
)
from crickbro_ml.train_player_forecast import verify_player_forecast_bundle
from crickbro_ml.train_win_prob import (
    FEATURE_SCHEMA_VERSION as WP_SCHEMA_VERSION,
    verify_artifact_bundle,
)

MODEL_FAMILIES = ("win_probability", "bowling_imitation", "bowling_outcome", "player_forecast")
SUPPORTED_FORMATS = ("T20", "ODI", "TEST")
SUPPORTED_PF_TASKS = ("BATTING", "BOWLING")
SUPPORTED_PF_HORIZONS = ("NEXT_1_MATCH", "ROLLING_5_MATCH")

_SAFE_VERSION_RE = re.compile(r"^[A-Za-z0-9._-]{1,128}$")
_SHA256_RE = re.compile(r"^[0-9a-f]{64}$")


class RegistryError(ValueError):
    """Base fail-closed error for registry, integrity, or rollback violations."""


class PathTraversalError(RegistryError):
    """Raised when an artifact path escapes the configured artifact_root."""


class RollbackError(RegistryError):
    """Raised when rollback verification or atomic pointer transition fails."""


@dataclass(frozen=True)
class ModelSlotKey:
    model_family: str
    format: str
    task: str
    horizon: str

    def __post_init__(self) -> None:
        fam = self.model_family.strip().lower()
        fmt = self.format.strip().upper()
        task = self.task.strip().upper()
        horizon = self.horizon.strip().upper()
        if fam not in MODEL_FAMILIES:
            raise RegistryError(f"Unsupported model_family: {self.model_family}")
        if fmt not in SUPPORTED_FORMATS:
            raise RegistryError(f"Unsupported format: {self.format}")
        object.__setattr__(self, "model_family", fam)
        object.__setattr__(self, "format", fmt)
        object.__setattr__(self, "task", task)
        object.__setattr__(self, "horizon", horizon)

    def as_key_str(self) -> str:
        return f"{self.model_family}:{self.format}:{self.task}:{self.horizon}"

    @classmethod
    def from_key_str(cls, raw: str) -> "ModelSlotKey":
        parts = [p.strip() for p in raw.split(":")]
        if len(parts) != 4:
            raise RegistryError(f"Invalid slot key '{raw}'; expected family:FORMAT:TASK:HORIZON.")
        return cls(model_family=parts[0], format=parts[1], task=parts[2], horizon=parts[3])


def win_prob_slot(fmt: str) -> ModelSlotKey:
    return ModelSlotKey("win_probability", fmt, "WIN_PROBABILITY", "MATCH")


def bowling_imitation_slot(fmt: str) -> ModelSlotKey:
    return ModelSlotKey("bowling_imitation", fmt, "IMITATION", "NEXT_OVER")


def bowling_outcome_slot(fmt: str) -> ModelSlotKey:
    return ModelSlotKey("bowling_outcome", fmt, "OUTCOME", "NEXT_OVER")


def player_forecast_slot(fmt: str, task: str, horizon: str) -> ModelSlotKey:
    fmt_u = fmt.strip().upper()
    task_u = task.strip().upper()
    hor_u = horizon.strip().upper()
    if task_u not in SUPPORTED_PF_TASKS:
        raise RegistryError(f"Unsupported player forecast task: {task}")
    if hor_u not in SUPPORTED_PF_HORIZONS:
        raise RegistryError(f"Unsupported player forecast horizon: {horizon}")
    return ModelSlotKey("player_forecast", fmt_u, task_u, hor_u)


@dataclass(frozen=True)
class LoadedSlotSnapshot:
    slot_key: ModelSlotKey
    version: str | None
    sha256: str | None
    manifest: dict[str, Any]
    bundle: dict[str, Any]
    generation: int
    via_registry: bool = True
    gates_passed: bool = False
    promoted: bool = False


def _validate_version(version: Any) -> str:
    v = str(version or "").strip()
    if not _SAFE_VERSION_RE.match(v) or ".." in v:
        raise RegistryError(f"Invalid model version identifier: {version!r}")
    return v


def _validate_sha256(sha256: str | None) -> str:
    s = str(sha256 or "").strip().lower()
    if not _SHA256_RE.match(s):
        raise RegistryError("Expected a valid 64-character hex SHA-256 checksum.")
    return s


def validate_artifact_dir(
    artifact_dir: Path,
    artifact_root: Path | None = None,
) -> Path:
    """Resolve and confine artifact_dir inside artifact_root if configured (anti-traversal & anti-symlink)."""
    raw_parts = artifact_dir.parts
    if any(p == ".." for p in raw_parts):
        raise PathTraversalError("Path traversal ('..') is forbidden in artifact path.")
    if artifact_dir.is_symlink():
        raise PathTraversalError("Symlinked artifact directories are forbidden.")
    resolved_dir = artifact_dir.resolve(strict=False)
    if artifact_root is not None:
        resolved_root = artifact_root.resolve(strict=False)
        if not resolved_dir.is_relative_to(resolved_root):
            raise PathTraversalError("Artifact directory escapes configured artifact_root.")
    if not resolved_dir.exists() or not resolved_dir.is_dir():
        raise FileNotFoundError("Artifact directory not found.")
    return resolved_dir


def validate_constituent_file(
    file_path: Path,
    resolved_dir: Path,
    artifact_root: Path | None = None,
) -> Path:
    """Ensure constituent artifact files are regular files inside resolved_dir / artifact_root (no symlinks)."""
    if file_path.is_symlink():
        raise PathTraversalError(f"Symlinked constituent artifact is forbidden: {file_path.name}")
    resolved_file = file_path.resolve(strict=False)
    if not resolved_file.is_relative_to(resolved_dir):
        raise PathTraversalError(f"Constituent artifact escapes artifact directory: {file_path.name}")
    if artifact_root is not None:
        resolved_root = artifact_root.resolve(strict=False)
        if not resolved_file.is_relative_to(resolved_root):
            raise PathTraversalError(f"Constituent artifact escapes artifact_root: {file_path.name}")
    return resolved_file


def resolve_artifact_dir_input(
    raw_dir: str | Path,
    artifact_root: Path | None = None,
) -> Path:
    p = Path(raw_dir)
    if any(part == ".." for part in p.parts):
        raise PathTraversalError(f"Path traversal ('..') is forbidden in artifact path: {raw_dir}")
    if not p.is_absolute():
        if artifact_root is None:
            raise PathTraversalError("Relative artifact_dir requires configured artifact_root.")
        p = artifact_root / p
    return validate_artifact_dir(p, artifact_root=artifact_root)


def _extract_gate_flag(
    model_family: str,
    manifest: dict[str, Any],
    bundle: dict[str, Any],
) -> tuple[bool, bool]:
    """Independently check gate satisfaction in manifest and bundle."""
    if model_family == "player_forecast":
        return (manifest.get("gates_passed") is True), (bundle.get("gates_passed") is True)

    if model_family == "win_probability":
        def _wp_ok(doc: dict[str, Any]) -> bool:
            if "gates_passed" in doc:
                if doc.get("gates_passed") is not True:
                    return False
            gate_rep = doc.get("gate_report")
            if isinstance(gate_rep, dict):
                return gate_rep.get("passes_all_gates") is True
            evals = doc.get("evaluations")
            if isinstance(evals, list) and evals:
                return all(isinstance(e, dict) and e.get("beats_baseline") is True for e in evals)
            return False

        return _wp_ok(manifest), _wp_ok(bundle)

    if model_family == "bowling_outcome":
        def _bo_ok(doc: dict[str, Any]) -> bool:
            if "gates_passed" in doc and doc.get("gates_passed") is not True:
                return False
            gate_rep = doc.get("gate_report")
            return isinstance(gate_rep, dict) and gate_rep.get("passes_all_gates") is True

        return _bo_ok(manifest), _bo_ok(bundle)

    if model_family == "bowling_imitation":
        def _bi_ok(doc: dict[str, Any]) -> bool:
            if doc.get("gates_passed") is not True:
                return False
            gate_rep = doc.get("gate_report")
            return isinstance(gate_rep, dict) and gate_rep.get("passes_all_gates") is True

        return _bi_ok(manifest), _bi_ok(bundle)

    return False, False


def _verify_slot_identity(
    slot_key: ModelSlotKey,
    manifest: dict[str, Any],
    bundle: dict[str, Any],
) -> None:
    fam = slot_key.model_family
    if fam == "win_probability":
        m_fmt = manifest.get("format")
        b_fmt = bundle.get("format")
        if m_fmt is not None and str(m_fmt).upper() != slot_key.format:
            raise RegistryError(f"Manifest format {m_fmt} does not match slot format {slot_key.format}.")
        if b_fmt is not None and str(b_fmt).upper() != slot_key.format:
            raise RegistryError(f"Bundle format {b_fmt} does not match slot format {slot_key.format}.")
        evals = manifest.get("evaluations") or bundle.get("evaluations") or []
        if evals and not any(str(e.get("format", "")).upper() == slot_key.format for e in evals):
            raise RegistryError(f"Evaluations lack coverage for slot format {slot_key.format}.")
        if manifest.get("feature_schema_version") != WP_SCHEMA_VERSION:
            raise RegistryError("Incompatible Win Probability feature_schema_version.")
        return

    if fam in ("bowling_imitation", "bowling_outcome"):
        if str(manifest.get("format", "")).upper() != slot_key.format:
            raise RegistryError(f"Manifest format {manifest.get('format')} != {slot_key.format}.")
        if str(bundle.get("format", "")).upper() != slot_key.format:
            raise RegistryError(f"Bundle format {bundle.get('format')} != {slot_key.format}.")
        expected_schema = BI_SCHEMA_VERSION if fam == "bowling_imitation" else BO_SCHEMA_VERSION
        if manifest.get("feature_schema_version") != expected_schema:
            raise RegistryError(f"Incompatible schema version for {fam}.")
        return

    if fam == "player_forecast":
        for field_name, expected_val in (
            ("format", slot_key.format),
            ("task", slot_key.task),
            ("horizon", slot_key.horizon),
        ):
            if str(manifest.get(field_name, "")).upper() != expected_val:
                raise RegistryError(f"Player forecast manifest {field_name} mismatch: {manifest.get(field_name)} != {expected_val}")
            if str(bundle.get(field_name, "")).upper() != expected_val:
                raise RegistryError(f"Player forecast bundle {field_name} mismatch: {bundle.get(field_name)} != {expected_val}")


def verify_slot_bundle(
    slot_key: ModelSlotKey,
    artifact_dir: Path,
    expected_sha256: str,
    *,
    artifact_root: Path | None = None,
    require_promoted_and_gates: bool = True,
) -> tuple[dict[str, Any], dict[str, Any], str, bool, bool]:
    """
    Fail-closed unified verifier reconciling all 4 CrickBro ML families.
    Verifies path confinement, constituent file symlink rejection, SHA-256 checksums,
    artifact_checksums parity, schema compatibility, slot identity, promoted=True,
    and gates_passed=True.
    """
    resolved_dir = validate_artifact_dir(artifact_dir, artifact_root=artifact_root)
    clean_sha = _validate_sha256(expected_sha256)

    fam = slot_key.model_family
    if fam == "player_forecast":
        validate_constituent_file(resolved_dir / "player_forecast_manifest.json", resolved_dir, artifact_root)
        validate_constituent_file(resolved_dir / "player_forecast_model.joblib", resolved_dir, artifact_root)
        manifest, bundle = verify_player_forecast_bundle(resolved_dir, expected_model_sha256=clean_sha, require_checksum=True)
    elif fam in ("win_probability", "bowling_imitation", "bowling_outcome"):
        manifest_file = validate_constituent_file(resolved_dir / "manifest.json", resolved_dir, artifact_root)
        validate_constituent_file(resolved_dir / "model.joblib", resolved_dir, artifact_root)
        if manifest_file.exists():
            try:
                raw_m = json.loads(manifest_file.read_text(encoding="utf-8"))
            except Exception:
                raw_m = None
            if isinstance(raw_m, dict) and isinstance(raw_m.get("artifact_checksums"), dict):
                for rel_name in raw_m["artifact_checksums"]:
                    if isinstance(rel_name, str) and Path(rel_name).name == rel_name:
                        validate_constituent_file(resolved_dir / rel_name, resolved_dir, artifact_root)
        if fam == "win_probability":
            manifest, bundle = verify_artifact_bundle(resolved_dir, expected_model_sha256=clean_sha, require_checksum=True)
        elif fam == "bowling_imitation":
            manifest, bundle = verify_bowling_imitation_bundle(resolved_dir, expected_model_sha256=clean_sha, require_checksum=True)
        else:
            manifest, bundle = verify_bowling_outcome_bundle(resolved_dir, expected_model_sha256=clean_sha, require_checksum=True)
    else:
        raise RegistryError(f"Unsupported model family: {fam}")

    version = _validate_version(manifest.get("version"))
    if _validate_version(bundle.get("version")) != version:
        raise RegistryError("Manifest version does not match bundle version.")

    _verify_slot_identity(slot_key, manifest, bundle)

    promoted_ok = (manifest.get("promoted") is True) and (bundle.get("promoted") is True)
    m_gates, b_gates = _extract_gate_flag(fam, manifest, bundle)
    gates_ok = m_gates and b_gates

    if require_promoted_and_gates:
        if not promoted_ok:
            raise RegistryError(f"Artifact {version} for {slot_key.as_key_str()} is not promoted (promoted=True required in manifest & bundle).")
        if not gates_ok:
            raise RegistryError(f"Artifact {version} for {slot_key.as_key_str()} failed independent gate verification (gates_passed=True required).")

    return manifest, bundle, version, promoted_ok, gates_ok


def compute_sha256_bytes(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(65536), b""):
            h.update(chunk)
    return h.hexdigest()


class ModelRegistry:
    """
    Thread-safe multi-slot registry supporting atomic swaps, multi-instance
    registry.json polling, fail-closed integrity checks, and < 5s rollback.
    """

    def __init__(
        self,
        registry_path: Path | None = None,
        artifact_root: Path | None = None,
        poll_interval_seconds: float = 1.0,
    ) -> None:
        self._lock = threading.RLock()
        self._registry_path = registry_path
        self._artifact_root = artifact_root.resolve(strict=False) if artifact_root else None
        self._poll_interval_seconds = max(0.01, float(poll_interval_seconds))
        self._generation: int = 0
        self._last_mtime_ns: int = -1
        self._last_poll_at: float = 0.0
        self._slots: dict[ModelSlotKey, LoadedSlotSnapshot] = {}
        self._slot_integrity: dict[ModelSlotKey, str] = {}
        self._integrity_status: str = "OK"
        self._last_error: str | None = None

    @property
    def registry_path(self) -> Path | None:
        return self._registry_path

    @property
    def artifact_root(self) -> Path | None:
        return self._artifact_root

    def configure(
        self,
        *,
        registry_path: Path | None = None,
        artifact_root: Path | None = None,
        poll_interval_seconds: float | None = None,
    ) -> None:
        with self._lock:
            self._registry_path = registry_path
            self._artifact_root = artifact_root.resolve(strict=False) if artifact_root else None
            if poll_interval_seconds is not None:
                self._poll_interval_seconds = max(0.01, float(poll_interval_seconds))
            self._last_mtime_ns = -1
            self._last_poll_at = 0.0

    def _empty_doc(self) -> dict[str, Any]:
        return {
            "schema_version": "1.0",
            "generation": self._generation,
            "updated_at_utc": datetime.now(timezone.utc).isoformat(),
            "slots": {},
        }

    def _read_registry_doc(self) -> dict[str, Any]:
        if self._registry_path is None or not self._registry_path.exists():
            return self._empty_doc()
        try:
            raw = self._registry_path.read_text(encoding="utf-8")
            doc = json.loads(raw)
        except Exception as exc:
            raise RegistryError(f"Corrupt registry metadata JSON: {exc}") from exc
        if not isinstance(doc, dict) or not isinstance(doc.get("slots"), dict):
            raise RegistryError("Registry metadata must be a JSON object with 'slots' mapping.")
        gen = doc.get("generation")
        if not isinstance(gen, int) or gen < 0:
            raise RegistryError("Registry metadata missing non-negative integer 'generation'.")
        return doc

    def _write_registry_doc_atomic(self, doc: dict[str, Any]) -> None:
        if self._registry_path is None:
            raise RegistryError("registry_path is not configured for atomic persistence.")
        self._registry_path.parent.mkdir(parents=True, exist_ok=True)
        payload = json.dumps(doc, indent=2, sort_keys=True)
        tmp_path: Path | None = None
        try:
            with tempfile.NamedTemporaryFile(
                "w",
                dir=self._registry_path.parent,
                prefix=f".tmp-{self._registry_path.name}-",
                suffix=".json",
                delete=False,
                encoding="utf-8",
            ) as tmp:
                tmp.write(payload)
                tmp.flush()
                os.fsync(tmp.fileno())
                tmp_path = Path(tmp.name)
            os.replace(tmp_path, self._registry_path)
            self._last_mtime_ns = self._registry_path.stat().st_mtime_ns
        except Exception as exc:
            if tmp_path is not None:
                tmp_path.unlink(missing_ok=True)
            raise RegistryError(f"Failed atomic write of registry.json: {exc}") from exc

    def _stored_dir_repr(self, resolved_dir: Path) -> str:
        if self._artifact_root is not None and resolved_dir.is_relative_to(self._artifact_root):
            return str(resolved_dir.relative_to(self._artifact_root))
        return str(resolved_dir)

    def register_and_activate(
        self,
        slot_key: ModelSlotKey,
        artifact_dir: Path,
        expected_sha256: str,
    ) -> LoadedSlotSnapshot:
        """
        Verify signed, promoted, gate-passed artifact and atomically activate it in slot_key,
        appending immutable version metadata to registry.json if configured.
        """
        with self._lock:
            manifest, bundle, version, promoted_ok, gates_ok = verify_slot_bundle(
                slot_key,
                artifact_dir,
                expected_sha256,
                artifact_root=self._artifact_root,
                require_promoted_and_gates=True,
            )
            resolved_dir = artifact_dir.resolve(strict=False)
            clean_sha = _validate_sha256(expected_sha256)

            doc = self._read_registry_doc() if (self._registry_path and self._registry_path.exists()) else self._empty_doc()
            key_str = slot_key.as_key_str()
            slot_rec = dict(doc["slots"].get(key_str) or {})
            versions = dict(slot_rec.get("versions") or {})
            prev_active = slot_rec.get("active_version")
            existing_ver = versions.get(version)
            if existing_ver is not None and existing_ver.get("sha256") != clean_sha:
                raise RegistryError(f"Immutable version {version} already registered with a different SHA-256.")

            versions[version] = {
                "version": version,
                "artifact_dir": self._stored_dir_repr(resolved_dir),
                "sha256": clean_sha,
                "feature_schema_version": manifest.get("feature_schema_version"),
                "promoted": True,
                "gates_passed": True,
                "registered_at_utc": existing_ver.get("registered_at_utc") if existing_ver else datetime.now(timezone.utc).isoformat(),
            }
            slot_rec["versions"] = versions
            if prev_active and prev_active != version:
                slot_rec["previous_version"] = prev_active
            slot_rec["active_version"] = version
            slot_rec["integrity_status"] = "OK"

            next_gen = max(self._generation, int(doc.get("generation", 0))) + 1
            doc["generation"] = next_gen
            doc["updated_at_utc"] = datetime.now(timezone.utc).isoformat()
            doc["slots"][key_str] = slot_rec

            if self._registry_path is not None:
                self._write_registry_doc_atomic(doc)

            snapshot = LoadedSlotSnapshot(
                slot_key=slot_key,
                version=version,
                sha256=clean_sha,
                manifest=manifest,
                bundle=bundle,
                generation=next_gen,
                via_registry=True,
                gates_passed=gates_ok,
                promoted=promoted_ok,
            )
            self._slots[slot_key] = snapshot
            self._slot_integrity[slot_key] = "OK"
            self._generation = next_gen
            self._integrity_status = "FAILED" if any(v == "FAILED" for v in self._slot_integrity.values()) else "OK"
            self._last_error = None
            return snapshot

    def register_version_only(
        self,
        slot_key: ModelSlotKey,
        artifact_dir: Path,
        expected_sha256: str,
    ) -> str:
        """Append a verified historical/candidate version into registry history without switching active pointer."""
        with self._lock:
            manifest, _, version, _, _ = verify_slot_bundle(
                slot_key,
                artifact_dir,
                expected_sha256,
                artifact_root=self._artifact_root,
                require_promoted_and_gates=True,
            )
            resolved_dir = artifact_dir.resolve(strict=False)
            clean_sha = _validate_sha256(expected_sha256)
            doc = self._read_registry_doc() if (self._registry_path and self._registry_path.exists()) else self._empty_doc()
            key_str = slot_key.as_key_str()
            slot_rec = dict(doc["slots"].get(key_str) or {})
            versions = dict(slot_rec.get("versions") or {})
            existing_ver = versions.get(version)
            if existing_ver is not None and existing_ver.get("sha256") != clean_sha:
                raise RegistryError(f"Immutable version {version} already registered with a different SHA-256.")
            versions[version] = {
                "version": version,
                "artifact_dir": self._stored_dir_repr(resolved_dir),
                "sha256": clean_sha,
                "feature_schema_version": manifest.get("feature_schema_version"),
                "promoted": True,
                "gates_passed": True,
                "registered_at_utc": existing_ver.get("registered_at_utc") if existing_ver else datetime.now(timezone.utc).isoformat(),
            }
            slot_rec["versions"] = versions
            next_gen = max(self._generation, int(doc.get("generation", 0))) + 1
            doc["generation"] = next_gen
            doc["updated_at_utc"] = datetime.now(timezone.utc).isoformat()
            doc["slots"][key_str] = slot_rec
            if self._registry_path is not None:
                self._write_registry_doc_atomic(doc)
            self._generation = next_gen
            return version

    def set_legacy_slot(
        self,
        slot_key: ModelSlotKey,
        manifest: dict[str, Any],
        bundle: dict[str, Any],
        sha256: str | None = None,
    ) -> LoadedSlotSnapshot:
        """Populate a slot for backward-compatible direct store tests (explicitly via_registry=False)."""
        with self._lock:
            self._generation += 1
            snapshot = LoadedSlotSnapshot(
                slot_key=slot_key,
                version=bundle.get("version") or manifest.get("version"),
                sha256=sha256,
                manifest=manifest,
                bundle=bundle,
                generation=self._generation,
                via_registry=False,
                gates_passed=bool(bundle.get("gates_passed", False)),
                promoted=bool(bundle.get("promoted", False)),
            )
            self._slots[slot_key] = snapshot
            self._slot_integrity[slot_key] = "OK"
            return snapshot

    def clear_family(self, model_family: str) -> None:
        with self._lock:
            keys = [k for k in self._slots if k.model_family == model_family]
            for k in keys:
                del self._slots[k]
                self._slot_integrity.pop(k, None)
            self._integrity_status = "FAILED" if any(v == "FAILED" for v in self._slot_integrity.values()) else "OK"

    def clear_all(self) -> None:
        with self._lock:
            self._slots.clear()
            self._slot_integrity.clear()
            self._integrity_status = "OK"
            self._last_error = None
            self._last_mtime_ns = -1

    def maybe_poll_refresh(self) -> None:
        """Check registry_path mtime monotonically if polling interval elapsed."""
        reg_path = self._registry_path
        if reg_path is None:
            return
        now = time.monotonic()
        with self._lock:
            if now - self._last_poll_at < self._poll_interval_seconds:
                return
            self._last_poll_at = now
            if not reg_path.exists():
                return
            stat_mtime = reg_path.stat().st_mtime_ns
            if stat_mtime == self._last_mtime_ns:
                return
        self.refresh_from_disk(force=True)

    def mark_startup_slot_failure(self, model_family: str, reason: str) -> None:
        with self._lock:
            self.clear_family(model_family)
            self._integrity_status = "FAILED"
            self._last_error = reason

    def set_verified_startup_slot(
        self,
        slot_key: ModelSlotKey,
        manifest: dict[str, Any],
        bundle: dict[str, Any],
        sha256: str,
        *,
        gates_passed: bool,
        promoted: bool,
    ) -> LoadedSlotSnapshot:
        """Store a startup-verified artifact in-memory (enforcing promoted & gates_passed)."""
        with self._lock:
            self._generation += 1
            snapshot = LoadedSlotSnapshot(
                slot_key=slot_key,
                version=bundle.get("version") or manifest.get("version"),
                sha256=sha256.lower(),
                manifest=manifest,
                bundle=bundle,
                generation=self._generation,
                via_registry=True,
                gates_passed=gates_passed,
                promoted=promoted,
            )
            self._slots[slot_key] = snapshot
            self._slot_integrity[slot_key] = "OK"
            self._integrity_status = "FAILED" if any(v == "FAILED" for v in self._slot_integrity.values()) else "OK"
            return snapshot

    def refresh_from_disk(self, force: bool = True) -> dict[str, Any]:
        """
        Atomically reload active slots from registry.json:
        - Explicitly removed slots or active_version=null prune stale in-memory entries.
        - Failed replacement verification preserves an already-healthy in-memory slot
          and never advances registry_generation, while reporting integrity_status=FAILED.
        - Corrupt registry.json fails closed while keeping valid in-memory slots intact.
        """
        with self._lock:
            if self._registry_path is None:
                return self.health_summary()
            try:
                doc = self._read_registry_doc()
            except RegistryError as exc:
                self._integrity_status = "FAILED"
                self._last_error = str(exc)
                raise

            new_gen = int(doc["generation"])
            if not force and new_gen == self._generation and self._last_mtime_ns != -1:
                return self.health_summary()

            new_slots: dict[ModelSlotKey, LoadedSlotSnapshot] = {}
            new_integrity: dict[ModelSlotKey, str] = {}
            slot_errors: list[str] = []

            for raw_key, rec in doc["slots"].items():
                try:
                    slot_key = ModelSlotKey.from_key_str(raw_key)
                except RegistryError as exc:
                    slot_errors.append(str(exc))
                    continue

                prev_snap = self._slots.get(slot_key)

                if not isinstance(rec, dict):
                    if prev_snap is not None:
                        new_slots[slot_key] = prev_snap
                    new_integrity[slot_key] = "FAILED"
                    slot_errors.append(f"Malformed slot record for {raw_key}")
                    continue

                active_ver = rec.get("active_version")
                if not active_ver:
                    # Explicit active_version=null demotion removes slot cleanly
                    new_integrity[slot_key] = "OK"
                    continue

                ver_rec = (rec.get("versions") or {}).get(active_ver)
                if not isinstance(ver_rec, dict):
                    if prev_snap is not None and prev_snap.version != active_ver:
                        new_slots[slot_key] = prev_snap
                    new_integrity[slot_key] = "FAILED"
                    slot_errors.append(f"Active version {active_ver} missing from history for {raw_key}")
                    continue

                try:
                    art_dir = resolve_artifact_dir_input(ver_rec.get("artifact_dir", ""), artifact_root=self._artifact_root)
                    manifest, bundle, ver, promoted_ok, gates_ok = verify_slot_bundle(
                        slot_key,
                        art_dir,
                        ver_rec.get("sha256", ""),
                        artifact_root=self._artifact_root,
                        require_promoted_and_gates=True,
                    )
                    if ver != active_ver:
                        raise RegistryError(f"Version mismatch {ver} != {active_ver}")
                    new_slots[slot_key] = LoadedSlotSnapshot(
                        slot_key=slot_key,
                        version=ver,
                        sha256=str(ver_rec["sha256"]).lower(),
                        manifest=manifest,
                        bundle=bundle,
                        generation=new_gen,
                        via_registry=True,
                        gates_passed=gates_ok,
                        promoted=promoted_ok,
                    )
                    new_integrity[slot_key] = "OK"
                except Exception as exc:
                    # If replacement failed, preserve already-healthy previous slot;
                    # if active artifact itself was compromised, clear fail-closed.
                    if prev_snap is not None and prev_snap.version != active_ver:
                        new_slots[slot_key] = prev_snap
                    new_integrity[slot_key] = "FAILED"
                    slot_errors.append(f"{raw_key}: {exc}")

            self._slots = new_slots
            self._slot_integrity = new_integrity
            if self._registry_path.exists():
                self._last_mtime_ns = self._registry_path.stat().st_mtime_ns
            self._last_poll_at = time.monotonic()

            if slot_errors or any(v == "FAILED" for v in new_integrity.values()):
                # Never advance active registry generation on a failed refresh
                self._integrity_status = "FAILED"
                self._last_error = "; ".join(slot_errors)
            else:
                self._generation = new_gen
                self._integrity_status = "OK"
                self._last_error = None
            return self.health_summary()

    def rollback_slot(
        self,
        slot_key: ModelSlotKey,
        target_version: str | None = None,
    ) -> dict[str, Any]:
        """
        Atomically roll back a slot to target_version (or previous_version, or NONE for
        Stage 1 deterministic fallback). If verification of the rollback target fails,
        aborts pointer update and preserves a valid active slot; if no valid slot remains,
        fails closed to Stage 1 deterministic fallback.
        """
        with self._lock:
            doc = self._read_registry_doc()
            key_str = slot_key.as_key_str()
            slot_rec = dict(doc["slots"].get(key_str) or {})
            if not slot_rec:
                raise RollbackError(f"No registry record found for slot {key_str}.")

            if target_version is not None and target_version.strip().upper() == "NONE":
                old_active = slot_rec.get("active_version")
                if old_active:
                    slot_rec["previous_version"] = old_active
                slot_rec["active_version"] = None
                slot_rec["integrity_status"] = "OK"
                next_gen = max(self._generation, int(doc.get("generation", 0))) + 1
                doc["generation"] = next_gen
                doc["updated_at_utc"] = datetime.now(timezone.utc).isoformat()
                doc["slots"][key_str] = slot_rec
                self._write_registry_doc_atomic(doc)
                self._slots.pop(slot_key, None)
                self._slot_integrity[slot_key] = "OK"
                self._generation = next_gen
                self._integrity_status = "FAILED" if any(v == "FAILED" for v in self._slot_integrity.values()) else "OK"
                self._last_error = None
                return {
                    "status": "ROLLED_BACK",
                    "slot": key_str,
                    "active_version": None,
                    "previous_version": slot_rec.get("previous_version"),
                    "generation": next_gen,
                    "mode": "STAGE1_FALLBACK",
                }

            resolved_target = _validate_version(target_version or slot_rec.get("previous_version"))
            versions = slot_rec.get("versions") or {}
            ver_rec = versions.get(resolved_target)
            if not isinstance(ver_rec, dict):
                raise RollbackError(f"Rollback target version '{resolved_target}' not found in history for {key_str}.")

            prev_snapshot = self._slots.get(slot_key)
            try:
                art_dir = resolve_artifact_dir_input(ver_rec.get("artifact_dir", ""), artifact_root=self._artifact_root)
                manifest, bundle, verified_ver, promoted_ok, gates_ok = verify_slot_bundle(
                    slot_key,
                    art_dir,
                    ver_rec.get("sha256", ""),
                    artifact_root=self._artifact_root,
                    require_promoted_and_gates=True,
                )
                if verified_ver != resolved_target:
                    raise RollbackError(f"Verified version {verified_ver} != target {resolved_target}.")
            except Exception as exc:
                self._last_error = f"Rollback to {resolved_target} failed: {exc}"
                # Preserve existing healthy slot if still valid; otherwise fail closed cleanly
                if prev_snapshot is None:
                    self._slot_integrity[slot_key] = "FAILED"
                    self._integrity_status = "FAILED"
                raise RollbackError(self._last_error) from exc

            old_active = slot_rec.get("active_version")
            if old_active and old_active != resolved_target:
                slot_rec["previous_version"] = old_active
            slot_rec["active_version"] = resolved_target
            slot_rec["integrity_status"] = "OK"

            next_gen = max(self._generation, int(doc.get("generation", 0))) + 1
            doc["generation"] = next_gen
            doc["updated_at_utc"] = datetime.now(timezone.utc).isoformat()
            doc["slots"][key_str] = slot_rec

            new_snapshot = LoadedSlotSnapshot(
                slot_key=slot_key,
                version=resolved_target,
                sha256=str(ver_rec["sha256"]).lower(),
                manifest=manifest,
                bundle=bundle,
                generation=next_gen,
                via_registry=True,
                gates_passed=gates_ok,
                promoted=promoted_ok,
            )

            # Atomic write before swapping memory; rollback in-memory on disk failure
            self._write_registry_doc_atomic(doc)
            self._slots[slot_key] = new_snapshot
            self._slot_integrity[slot_key] = "OK"
            self._generation = next_gen
            self._integrity_status = "FAILED" if any(v == "FAILED" for v in self._slot_integrity.values()) else "OK"
            self._last_error = None
            return {
                "status": "ROLLED_BACK",
                "slot": key_str,
                "active_version": resolved_target,
                "previous_version": slot_rec.get("previous_version"),
                "generation": next_gen,
                "mode": "MODEL_ACTIVE",
            }

    def get_active(self, slot_key: ModelSlotKey, *, poll: bool = True) -> LoadedSlotSnapshot | None:
        if poll:
            try:
                self.maybe_poll_refresh()
            except Exception:
                # Poll failure isolates integrity error without crashing requests for valid slots
                pass
        with self._lock:
            snap = self._slots.get(slot_key)
            if snap is None:
                return None
            if snap.via_registry:
                if (
                    snap.manifest.get("promoted") is not True
                    or snap.bundle.get("promoted") is not True
                    or not snap.gates_passed
                ):
                    return None
            return snap

    def get_any_family_snapshot(self, model_family: str) -> LoadedSlotSnapshot | None:
        with self._lock:
            for k, snap in self._slots.items():
                if k.model_family == model_family:
                    return snap
            return None

    def list_family_snapshots(self, model_family: str) -> list[LoadedSlotSnapshot]:
        with self._lock:
            return [snap for k, snap in self._slots.items() if k.model_family == model_family]

    def _build_slots_summary_locked(self) -> dict[str, dict[str, Any]]:
        slots_out: dict[str, dict[str, Any]] = {}
        all_keys = set(self._slots.keys()) | set(self._slot_integrity.keys())
        for k in sorted(all_keys, key=lambda item: item.as_key_str()):
            snap = self._slots.get(k)
            integrity = self._slot_integrity.get(k, "OK")
            if snap is not None:
                slots_out[k.as_key_str()] = {
                    "loaded": True,
                    "promoted": bool(snap.bundle.get("promoted", False)),
                    "gates_passed": snap.gates_passed,
                    "version": snap.version,
                    "sha256_prefix": snap.sha256[:12] if snap.sha256 else None,
                    "integrity_status": integrity,
                }
            else:
                slots_out[k.as_key_str()] = {
                    "loaded": False,
                    "promoted": False,
                    "gates_passed": False,
                    "version": None,
                    "sha256_prefix": None,
                    "integrity_status": integrity,
                }
        return slots_out

    def health_summary(self) -> dict[str, Any]:
        with self._lock:
            return {
                "registry_generation": self._generation,
                "integrity_status": self._integrity_status,
                "slots": self._build_slots_summary_locked(),
            }

    def health_snapshot(self) -> dict[str, Any]:
        """Read registry_generation, integrity_status, slots, and flat family snapshots under one lock."""
        with self._lock:
            def _first(fam: str) -> LoadedSlotSnapshot | None:
                for k in sorted(self._slots.keys(), key=lambda item: item.as_key_str()):
                    if k.model_family == fam:
                        return self._slots[k]
                return None

            return {
                "registry_generation": self._generation,
                "integrity_status": self._integrity_status,
                "slots": self._build_slots_summary_locked(),
                "wp_snap": _first("win_probability"),
                "bi_snap": _first("bowling_imitation"),
                "bo_snap": _first("bowling_outcome"),
                "pf_snap": _first("player_forecast"),
            }
