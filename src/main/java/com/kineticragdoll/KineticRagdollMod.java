package com.kineticragdoll;

//? if fabric {
import net.fabricmc.api.ModInitializer;
//?} else if forge {
/*import com.kineticragdoll.client.KineticRagdollClient;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.IExtensionPoint;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.network.NetworkConstants;
*///?} else if neoforge {
/*import com.kineticragdoll.client.KineticRagdollClient;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;
*///?}
//? if >=1.21.11 {
import net.minecraft.resources.Identifier;
//?} else {
/*import net.minecraft.resources.ResourceLocation;
*///?}
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

//? if forge || neoforge {
/*@Mod(KineticRagdollMod.MOD_ID)
*///?}
public class KineticRagdollMod
//? if fabric {
	implements ModInitializer
//?}
{
	public static final String MOD_ID = "kinetic_ragdoll";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

//? if fabric {
	@Override
	public void onInitialize() {
		LOGGER.info("Kinetic Ragdoll initialized (Source/GTA4 heavy physics engine ready)");
	}
//?} else if forge {
	/*public KineticRagdollMod() {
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
*///?} else if neoforge && >=1.21.11 {
	/*public KineticRagdollMod(IEventBus modEventBus, ModContainer modContainer) {
		LOGGER.info("Kinetic Ragdoll initialized (Source/GTA4 heavy physics engine ready)");
		if (FMLEnvironment.getDist() == Dist.CLIENT) {
			KineticRagdollClient.init(modEventBus, modContainer);
		}
	}
*///?} else if neoforge {
	/*public KineticRagdollMod(IEventBus modEventBus, ModContainer modContainer) {
		LOGGER.info("Kinetic Ragdoll initialized (Source/GTA4 heavy physics engine ready)");
		if (FMLEnvironment.dist == Dist.CLIENT) {
			KineticRagdollClient.init(modEventBus, modContainer);
		}
	}
*///?}

//? if >=1.21.11 {
	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}
//?} else if >=1.21 {
	/*public static ResourceLocation id(String path) {
		return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
	}
*///?} else {
	/*public static ResourceLocation id(String path) {
		return new ResourceLocation(MOD_ID, path);
	}
*///?}
}
