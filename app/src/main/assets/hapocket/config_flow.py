"""Einrichtung: ein Klick, keine Eingaben – die App ist auf demselben Gerät.

Unter "Konfigurieren" lassen sich bis zu drei Einträge wählen, die im Standby unter der Uhr stehen.
"""

from __future__ import annotations

from typing import Any

import voluptuous as vol

from homeassistant.config_entries import ConfigEntry, ConfigFlow, ConfigFlowResult, OptionsFlow
from homeassistant.core import callback
from homeassistant.helpers import selector

from .const import CONF_STANDBY_INFO, DOMAIN


class PocketConfigFlow(ConfigFlow, domain=DOMAIN):
    VERSION = 1

    async def async_step_user(self, user_input: dict[str, Any] | None = None) -> ConfigFlowResult:
        if user_input is not None:
            return self.async_create_entry(title="HA-Pocket", data={})
        return self.async_show_form(step_id="user")

    async def async_step_zeroconf(self, discovery_info: Any) -> ConfigFlowResult:
        await self.async_set_unique_id(DOMAIN)
        self._abort_if_unique_id_configured()
        return await self.async_step_user()

    @staticmethod
    @callback
    def async_get_options_flow(config_entry: ConfigEntry) -> OptionsFlow:
        return PocketOptionsFlow()


class PocketOptionsFlow(OptionsFlow):
    async def async_step_init(self, user_input: dict[str, Any] | None = None) -> ConfigFlowResult:
        errors: dict[str, str] = {}
        if user_input is not None:
            if len(user_input.get(CONF_STANDBY_INFO, [])) > 3:
                errors[CONF_STANDBY_INFO] = "too_many"
            else:
                return self.async_create_entry(data=user_input)
        current = (user_input or self.config_entry.options).get(CONF_STANDBY_INFO, [])
        schema = vol.Schema({
            vol.Optional(CONF_STANDBY_INFO, description={"suggested_value": current}):
                selector.EntitySelector(selector.EntitySelectorConfig(multiple=True)),
        })
        return self.async_show_form(step_id="init", data_schema=schema, errors=errors)
