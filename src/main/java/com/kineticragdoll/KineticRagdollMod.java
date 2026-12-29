package com.kineticragdoll;

import com.kineticragdoll.client.KineticRagdollClient;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.IExtensionPoint;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.network.NetworkConstants;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Mod(KineticRagdollMod.MOD_ID)
public class KineticRagdollMod {
	public static final String MOD_ID = "kinetic_ragdoll";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	public KineticRagdollMod() {
		// Pure client-side mod: ignore server/client version checks in multiplayer server lists
		ModLoadingContext.get().registerExtensionPoint(
			IExtensionPoint.DisplayTest.class,
			() -> new IExtensionPoint.DisplayTest(() -> NetworkConstants.IGNORESERVERONLY, (remote, isServer) -> true)
		);
		LOGGER.info("Kinetic Ragdoll initialized (Source/GTA4 heavy physics engine ready)");
		DistExecutor.unsafeRunWhenOn(
			Dist.CLIENT,
			() -> () -> KineticRagdollClient.init(FMLJavaModLoadingContext.get().getModEventBus())
		);
	}

	public static ResourceLocation id(String path) {
		return new ResourceLocation(MOD_ID, path);
	}
}
