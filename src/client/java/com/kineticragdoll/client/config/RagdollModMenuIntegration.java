package com.kineticragdoll.client.config;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;

/**
 * Optional Mod Menu integration so users with Mod Menu installed see a Config button
 * on the Mods list, without making Mod Menu a hard runtime dependency.
 */
public final class RagdollModMenuIntegration implements ModMenuApi {
	@Override
	public ConfigScreenFactory<?> getModConfigScreenFactory() {
		return RagdollConfigScreen::new;
	}
}
