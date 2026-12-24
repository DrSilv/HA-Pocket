"""Speicherort „SD-Karte“ für HA-Backups.

Die App blendet den Backup-Ordner der eingelegten SD-Karte unter SD_MOUNT ins Linux ein
(nur wenn beim Start von Home Assistant eine Karte steckt). Hier wird er als zusätzlicher
Speicherort angeboten: Einstellungen → System → Backups → Speicherorte.
"""

from __future__ import annotations

from collections.abc import AsyncIterator, Callable, Coroutine
import json
import logging
import os
from pathlib import Path
from tarfile import TarError
from typing import Any

from homeassistant.components.backup import (
    AgentBackup,
    BackupAgent,
    BackupAgentError,
    BackupNotFound,
)
from homeassistant.components.backup.util import read_backup, suggested_filename
from homeassistant.core import HomeAssistant, callback

from .const import DOMAIN
from .lang import tr

_LOGGER = logging.getLogger(__name__)

SD_MOUNT = Path("/media/hapocket_sd")
CHUNK = 1024 * 1024
DATA_LISTENERS = f"{DOMAIN}_backup_listeners"


def sd_state() -> str:
    """Zustand der SD-Karte im Linux: ok | missing (nicht eingeblendet) | readonly: <Fehler>.

    Geprüft wird mit einer echten Probedatei – os.access() kann unter proot danebenliegen.
    """
    if not SD_MOUNT.is_dir():
        return "missing"
    probe = SD_MOUNT / ".hapocket_probe"
    try:
        probe.write_bytes(b"ok")
        probe.unlink()
    except OSError as err:
        return f"readonly: {err}"
    return "ok"


def sd_available() -> bool:
    """Ist die SD-Karte eingeblendet und beschreibbar?"""
    return sd_state() == "ok"


async def async_get_backup_agents(hass: HomeAssistant, **kwargs: Any) -> list[BackupAgent]:
    """Speicherort nur anbieten, wenn eine SD-Karte da ist."""
    if not hass.config_entries.async_loaded_entries(DOMAIN):
        return []
    if not await hass.async_add_executor_job(sd_available):
        return []
    return [SdCardBackupAgent(hass)]


@callback
def async_register_backup_agents_listener(
    hass: HomeAssistant, *, listener: Callable[[], None], **kwargs: Any
) -> Callable[[], None]:
    """Backup-Verwaltung benachrichtigen, wenn die Erweiterung geladen/entladen wird."""
    hass.data.setdefault(DATA_LISTENERS, []).append(listener)

    @callback
    def remove() -> None:
        hass.data.get(DATA_LISTENERS, []).remove(listener)

    return remove


@callback
def async_notify_backup_listeners(hass: HomeAssistant) -> None:
    """Aus __init__.py nach Setup/Unload aufrufen."""
    for listener in list(hass.data.get(DATA_LISTENERS, [])):
        listener()


class SdCardBackupAgent(BackupAgent):
    """Backups als .tar-Dateien auf der SD-Karte."""

    domain = DOMAIN
    unique_id = "sdcard"

    def __init__(self, hass: HomeAssistant) -> None:
        self._hass = hass
        self.name = tr(hass, "SD-Karte", "SD card")

    def _check(self) -> None:
        if not sd_available():
            raise BackupAgentError(tr(self._hass, "SD-Karte nicht verfügbar", "SD card not available"))

    def _scan(self) -> dict[str, tuple[AgentBackup, Path]]:
        found: dict[str, tuple[AgentBackup, Path]] = {}
        if not sd_available():
            return found
        for path in SD_MOUNT.glob("*.tar"):
            try:
                backup = read_backup(path)
                found[backup.backup_id] = (backup, path)
            except (OSError, TarError, json.JSONDecodeError, KeyError, ValueError) as err:
                _LOGGER.warning("Backup auf der SD-Karte unlesbar: %s (%s)", path.name, err)
        return found

    async def _find(self, backup_id: str) -> tuple[AgentBackup, Path]:
        found = await self._hass.async_add_executor_job(self._scan)
        if backup_id not in found:
            raise BackupNotFound(tr(
                self._hass, f"Backup {backup_id} nicht auf der SD-Karte", f"Backup {backup_id} is not on the SD card"))
        return found[backup_id]

    async def async_list_backups(self, **kwargs: Any) -> list[AgentBackup]:
        found = await self._hass.async_add_executor_job(self._scan)
        return [b for b, _ in found.values()]

    async def async_get_backup(self, backup_id: str, **kwargs: Any) -> AgentBackup:
        return (await self._find(backup_id))[0]

    async def async_download_backup(self, backup_id: str, **kwargs: Any) -> AsyncIterator[bytes]:
        _, path = await self._find(backup_id)
        f = await self._hass.async_add_executor_job(path.open, "rb")

        async def stream() -> AsyncIterator[bytes]:
            try:
                while chunk := await self._hass.async_add_executor_job(f.read, CHUNK):
                    yield chunk
            finally:
                await self._hass.async_add_executor_job(f.close)

        return stream()

    async def async_upload_backup(
        self,
        *,
        open_stream: Callable[[], Coroutine[Any, Any, AsyncIterator[bytes]]],
        backup: AgentBackup,
        on_progress: Callable[..., None] | None = None,
        **kwargs: Any,
    ) -> None:
        await self._hass.async_add_executor_job(self._check)
        target = SD_MOUNT / suggested_filename(backup)
        if target.parent != SD_MOUNT:
            raise BackupAgentError(tr(
                self._hass, f"Ungültiger Dateiname: {target.name}", f"Invalid file name: {target.name}"))
        tmp = target.with_name(target.name + ".part")
        f = await self._hass.async_add_executor_job(tmp.open, "wb")
        done = 0
        try:
            async for chunk in await open_stream():
                await self._hass.async_add_executor_job(f.write, chunk)
                done += len(chunk)
                if on_progress:
                    on_progress(bytes_uploaded=done)
            await self._hass.async_add_executor_job(f.flush)
            await self._hass.async_add_executor_job(os.fsync, f.fileno())
        except Exception:
            await self._hass.async_add_executor_job(f.close)
            await self._hass.async_add_executor_job(tmp.unlink, True)
            raise
        await self._hass.async_add_executor_job(f.close)
        await self._hass.async_add_executor_job(os.replace, tmp, target)
        _LOGGER.info("Backup auf SD-Karte gespeichert: %s (%d MB)", target.name, done // 1_000_000)

    async def async_delete_backup(self, backup_id: str, **kwargs: Any) -> None:
        _, path = await self._find(backup_id)
        await self._hass.async_add_executor_job(path.unlink, True)
