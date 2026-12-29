package com.kineticragdoll;

import com.kineticragdoll.client.KineticRagdollClient;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Mod(KineticRagdollMod.MOD_ID)
public class KineticRagdollMod {
	public static final String MOD_ID = "kinetic_ragdoll";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	public KineticRagdollMod(IEventBus modEventBus, ModContainer modContainer) {
		LOGGER.info("Kinetic Ragdoll initialized (Source/GTA4 heavy physics engine ready)");
		if (FMLEnvironment.dist == Dist.CLIENT) {
			KineticRagdollClient.init(modEventBus, modContainer);
		}
	}

	public static ResourceLocation id(String path) {
		return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
	}
}
