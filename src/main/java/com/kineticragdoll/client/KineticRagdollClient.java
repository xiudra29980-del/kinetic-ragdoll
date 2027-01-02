package com.kineticragdoll.client;

import com.kineticragdoll.KineticRagdollMod;
import com.kineticragdoll.client.config.RagdollConfig;
import com.kineticragdoll.client.config.RagdollConfigScreen;
import com.kineticragdoll.client.ragdoll.RagdollManager;
import com.kineticragdoll.physics.PhysicsConfig;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.util.function.Consumer;
//? if fabric {
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
//? if >=1.21 {
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientWorldEvents;
//?}
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
//? if <=1.21.1 {
/*import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
*///?}
//?} else if forge {
/*import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraftforge.client.ConfigScreenHandler;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModLoadingContext;
*///?} else if neoforge && <=1.21.1 {
/*import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.NeoForge;
*///?} else if neoforge {
/*import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.NeoForge;
*///?}
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

public class KineticRagdollClient
//? if fabric {
	implements ClientModInitializer
//?}
{
//? if >=1.21.11 {
	private static KeyMapping.Category keyCategory;
//?}
	private static KeyMapping openMenuKey;
	private static KeyMapping grabCorpseKey;
	private static boolean pendingOpenConfigScreen;
	private static ClientLevel lastWorld;

	public static boolean isGrabKeyDown() {
		Minecraft mc = Minecraft.getInstance();
		return grabCorpseKey != null && grabCorpseKey.isDown() && mc.screen == null;
	}

//? if fabric {
	@Override
	public void onInitializeClient() {
		RagdollConfig.get();

		//? if >=1.21.11 {
		keyCategory = KeyMapping.Category.register(KineticRagdollMod.id("main"));
		openMenuKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
			"key.kinetic_ragdoll.open_menu",
			GLFW.GLFW_KEY_K,
			keyCategory
		));
		grabCorpseKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
			"key.kinetic_ragdoll.grab_corpse",
			GLFW.GLFW_KEY_G,
			keyCategory
		));
		//?} else {
		/*openMenuKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
			"key.kinetic_ragdoll.open_menu",
			GLFW.GLFW_KEY_K,
			"key.category.kinetic_ragdoll.main"
		));
		grabCorpseKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
			"key.kinetic_ragdoll.grab_corpse",
			GLFW.GLFW_KEY_G,
			"key.category.kinetic_ragdoll.main"
		));
		*///?}

		ClientTickEvents.END_CLIENT_TICK.register(KineticRagdollClient::tickClient);

		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) ->
			client.execute(() -> {
				lastWorld = null;
				RagdollManager.getInstance().clearAll();
			})
		);
		//? if >=1.21 {
		ClientWorldEvents.AFTER_CLIENT_WORLD_CHANGE.register((client, world) -> {
			lastWorld = world;
			RagdollManager.getInstance().clearAll();
		});
		//?}

		//? if <=1.21.1 {
		/*WorldRenderEvents.BEFORE_ENTITIES.register(context -> {
			ClientLevel world = context.world();
			if (lastWorld != world) {
				lastWorld = world;
				RagdollManager.getInstance().clearAll();
			}
			RagdollManager.getInstance().stepFrame(world);
		});
		WorldRenderEvents.AFTER_ENTITIES.register(context ->
			RagdollManager.getInstance().renderWorld(
				context.world(),
				context.matrixStack(),
				context.consumers(),
				context.frustum(),
				context.camera().getPosition()
			)
		);
		*///?}

		ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
			registerRagdollCommand(
				dispatcher,
				ClientCommandManager::literal,
				ClientCommandManager::argument,
				(src, msg) -> src.sendFeedback(msg),
				(src, msg) -> src.sendError(msg)
			)
		);
		KineticRagdollMod.LOGGER.info("Kinetic Ragdoll client initialized (Preset: {})", RagdollConfig.get().preset);
	}
//?} else if forge {
	/*public static void init(IEventBus modEventBus) {
		RagdollConfig.get();

		openMenuKey = new KeyMapping(
			"key.kinetic_ragdoll.open_menu",
			GLFW.GLFW_KEY_K,
			"key.category.kinetic_ragdoll.main"
		);
		grabCorpseKey = new KeyMapping(
			"key.kinetic_ragdoll.grab_corpse",
			GLFW.GLFW_KEY_G,
			"key.category.kinetic_ragdoll.main"
		);

		modEventBus.addListener(KineticRagdollClient::onRegisterKeyMappings);
		ModLoadingContext.get().registerExtensionPoint(
			ConfigScreenHandler.ConfigScreenFactory.class,
			() -> new ConfigScreenHandler.ConfigScreenFactory((mc, parent) -> new RagdollConfigScreen(parent))
		);

		IEventBus forgeBus = MinecraftForge.EVENT_BUS;
		forgeBus.addListener(KineticRagdollClient::onClientTick);
		forgeBus.addListener(KineticRagdollClient::onLoggingOut);
		forgeBus.addListener(KineticRagdollClient::onRenderLevelStage);
		forgeBus.addListener(KineticRagdollClient::onRegisterClientCommands);

		KineticRagdollMod.LOGGER.info("Kinetic Ragdoll client initialized (Preset: {})", RagdollConfig.get().preset);
	}

	private static void onRegisterKeyMappings(RegisterKeyMappingsEvent event) {
		event.register(openMenuKey);
		event.register(grabCorpseKey);
	}

	private static void onClientTick(TickEvent.ClientTickEvent event) {
		if (event.phase == TickEvent.Phase.END) {
			tickClient(Minecraft.getInstance());
		}
	}

	private static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
		Minecraft.getInstance().execute(() -> {
			lastWorld = null;
			RagdollManager.getInstance().clearAll();
		});
	}

	private static void onRenderLevelStage(RenderLevelStageEvent event) {
		Minecraft mc = Minecraft.getInstance();
		ClientLevel world = mc.level;
		if (world == null) {
			return;
		}
		if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_SOLID_BLOCKS) {
			if (lastWorld != world) {
				lastWorld = world;
				RagdollManager.getInstance().clearAll();
			}
			RagdollManager.getInstance().stepFrame(world);
		} else if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
			MultiBufferSource.BufferSource bufferSource = mc.renderBuffers().bufferSource();
			RagdollManager.getInstance().renderWorld(
				world,
				event.getPoseStack(),
				bufferSource,
				event.getFrustum(),
				event.getCamera().getPosition()
			);
			bufferSource.endBatch();
		}
	}

	private static void onRegisterClientCommands(RegisterClientCommandsEvent event) {
		registerRagdollCommand(
			event.getDispatcher(),
			Commands::literal,
			Commands::argument,
			(src, msg) -> src.sendSuccess(() -> msg, false),
			CommandSourceStack::sendFailure
		);
	}
*///?} else if neoforge && >=1.21.11 {
	/*public static void init(IEventBus modEventBus, ModContainer modContainer) {
		RagdollConfig.get();

		keyCategory = new KeyMapping.Category(KineticRagdollMod.id("main"));
		openMenuKey = new KeyMapping(
			"key.kinetic_ragdoll.open_menu",
			GLFW.GLFW_KEY_K,
			keyCategory
		);
		grabCorpseKey = new KeyMapping(
			"key.kinetic_ragdoll.grab_corpse",
			GLFW.GLFW_KEY_G,
			keyCategory
		);

		modEventBus.addListener(KineticRagdollClient::onRegisterKeyMappings);
		modContainer.registerExtensionPoint(
			IConfigScreenFactory.class,
			(container, parent) -> new RagdollConfigScreen(parent)
		);

		IEventBus gameBus = NeoForge.EVENT_BUS;
		gameBus.addListener(KineticRagdollClient::onClientTickPost);
		gameBus.addListener(KineticRagdollClient::onLoggingOut);
		gameBus.addListener(KineticRagdollClient::onRegisterClientCommands);

		KineticRagdollMod.LOGGER.info("Kinetic Ragdoll client initialized (Preset: {})", RagdollConfig.get().preset);
	}

	private static void onRegisterKeyMappings(RegisterKeyMappingsEvent event) {
		event.registerCategory(keyCategory);
		event.register(openMenuKey);
		event.register(grabCorpseKey);
	}

	private static void onClientTickPost(ClientTickEvent.Post event) {
		tickClient(Minecraft.getInstance());
	}

	private static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
		Minecraft.getInstance().execute(() -> {
			lastWorld = null;
			RagdollManager.getInstance().clearAll();
		});
	}

	private static void onRegisterClientCommands(RegisterClientCommandsEvent event) {
		registerRagdollCommand(
			event.getDispatcher(),
			Commands::literal,
			Commands::argument,
			(src, msg) -> src.sendSuccess(() -> msg, false),
			CommandSourceStack::sendFailure
		);
	}
*///?} else if neoforge {
	/*public static void init(IEventBus modEventBus, ModContainer modContainer) {
		RagdollConfig.get();

		openMenuKey = new KeyMapping(
			"key.kinetic_ragdoll.open_menu",
			GLFW.GLFW_KEY_K,
			"key.category.kinetic_ragdoll.main"
		);
		grabCorpseKey = new KeyMapping(
			"key.kinetic_ragdoll.grab_corpse",
			GLFW.GLFW_KEY_G,
			"key.category.kinetic_ragdoll.main"
		);

		modEventBus.addListener(KineticRagdollClient::onRegisterKeyMappings);
		modContainer.registerExtensionPoint(
			IConfigScreenFactory.class,
			(container, parent) -> new RagdollConfigScreen(parent)
		);

		IEventBus gameBus = NeoForge.EVENT_BUS;
		gameBus.addListener(KineticRagdollClient::onClientTickPost);
		gameBus.addListener(KineticRagdollClient::onLoggingOut);
		gameBus.addListener(KineticRagdollClient::onRenderLevelStage);
		gameBus.addListener(KineticRagdollClient::onRegisterClientCommands);

		KineticRagdollMod.LOGGER.info("Kinetic Ragdoll client initialized (Preset: {})", RagdollConfig.get().preset);
	}

	private static void onRegisterKeyMappings(RegisterKeyMappingsEvent event) {
		event.register(openMenuKey);
		event.register(grabCorpseKey);
	}

	private static void onClientTickPost(ClientTickEvent.Post event) {
		tickClient(Minecraft.getInstance());
	}

	private static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
		Minecraft.getInstance().execute(() -> {
			lastWorld = null;
			RagdollManager.getInstance().clearAll();
		});
	}

	private static void onRenderLevelStage(RenderLevelStageEvent event) {
		Minecraft mc = Minecraft.getInstance();
		ClientLevel world = mc.level;
		if (world == null) {
			return;
		}
		if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_SOLID_BLOCKS) {
			if (lastWorld != world) {
				lastWorld = world;
				RagdollManager.getInstance().clearAll();
			}
			RagdollManager.getInstance().stepFrame(world);
		} else if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
			MultiBufferSource.BufferSource bufferSource = mc.renderBuffers().bufferSource();
			RagdollManager.getInstance().renderWorld(
				world,
				event.getPoseStack(),
				bufferSource,
				event.getFrustum(),
				event.getCamera().getPosition()
			);
			bufferSource.endBatch();
		}
	}

	private static void onRegisterClientCommands(RegisterClientCommandsEvent event) {
		registerRagdollCommand(
			event.getDispatcher(),
			Commands::literal,
			Commands::argument,
			(src, msg) -> src.sendSuccess(() -> msg, false),
			CommandSourceStack::sendFailure
		);
	}
*///?}

	private static void tickClient(Minecraft client) {
		if (client.level != lastWorld) {
			lastWorld = client.level;
			RagdollManager.getInstance().clearAll();
		}
		if (pendingOpenConfigScreen && client.screen == null) {
			pendingOpenConfigScreen = false;
			client.setScreen(new RagdollConfigScreen(null));
			return;
		}
		while (openMenuKey != null && openMenuKey.consumeClick()) {
			if (client.screen == null) {
				client.setScreen(new RagdollConfigScreen(null));
			}
		}
	}

	@FunctionalInterface
	private interface LiteralFactory<S> {
		LiteralArgumentBuilder<S> create(String name);
	}

	@FunctionalInterface
	private interface ArgFactory<S> {
		<T> com.mojang.brigadier.builder.RequiredArgumentBuilder<S, T> create(String name, com.mojang.brigadier.arguments.ArgumentType<T> type);
	}

	@FunctionalInterface
	private interface FeedbackSink<S> {
		void send(S source, Component message);
	}

	private static <S> void registerRagdollCommand(
		CommandDispatcher<S> dispatcher,
		LiteralFactory<S> lit,
		ArgFactory<S> arg,
		FeedbackSink<S> ok,
		FeedbackSink<S> err
	) {
		dispatcher.register(lit.create("ragdoll")
			.executes(ctx -> {
				pendingOpenConfigScreen = true;
				return 1;
			})
			.then(lit.create("menu").executes(ctx -> {
				pendingOpenConfigScreen = true;
				return 1;
			}))
			.then(lit.create("gui").executes(ctx -> {
				pendingOpenConfigScreen = true;
				return 1;
			}))
			.then(lit.create("toggle").executes(ctx -> {
				RagdollConfig cfg = RagdollConfig.get();
				cfg.enabled = !cfg.enabled;
				cfg.save();
				if (!cfg.enabled) {
					RagdollManager.getInstance().clearAll();
				}
				ok.send(ctx.getSource(), Component.translatable(
					cfg.enabled ? "kinetic_ragdoll.command.toggle.enabled" : "kinetic_ragdoll.command.toggle.disabled"
				));
				return 1;
			}))
			.then(lit.create("clear").executes(ctx -> {
				int count = RagdollManager.getInstance().getActiveCount();
				RagdollManager.getInstance().clearAll();
				ok.send(ctx.getSource(), Component.translatable("kinetic_ragdoll.command.clear", count));
				return 1;
			}))
			.then(lit.create("reload").executes(ctx -> {
				RagdollConfig cfg = RagdollConfig.reload();
				ok.send(ctx.getSource(), Component.translatable("kinetic_ragdoll.command.reload", cfg.preset.name()));
				return 1;
			}))
			.then(lit.create("preset")
				.then(arg.create("name", StringArgumentType.word())
					.suggests((ctx, builder) -> {
						for (PhysicsConfig.Preset p : PhysicsConfig.Preset.values()) {
							builder.suggest(p.name().toLowerCase());
						}
						return builder.buildFuture();
					})
					.executes(ctx -> {
						String raw = StringArgumentType.getString(ctx, "name").toUpperCase();
						try {
							PhysicsConfig.Preset preset = PhysicsConfig.Preset.valueOf(raw);
							RagdollConfig.get().applyPreset(preset);
							ok.send(ctx.getSource(), Component.translatable("kinetic_ragdoll.command.preset.set", preset.name()));
							return 1;
						} catch (IllegalArgumentException e) {
							err.send(ctx.getSource(), Component.translatable("kinetic_ragdoll.command.preset.unknown"));
							return 0;
						}
					})))
			.then(lit.create("lifetime")
				.then(arg.create("seconds", FloatArgumentType.floatArg(2.0f, 300.0f))
					.executes(ctx -> {
						float sec = FloatArgumentType.getFloat(ctx, "seconds");
						RagdollConfig cfg = RagdollConfig.get();
						cfg.corpseLifetimeSeconds = sec;
						cfg.save();
						ok.send(ctx.getSource(), Component.translatable("kinetic_ragdoll.command.lifetime", sec));
						return 1;
					})))
			.then(lit.create("impulse")
				.then(arg.create("multiplier", FloatArgumentType.floatArg(0.2f, 4.0f))
					.executes(ctx -> {
						float mul = FloatArgumentType.getFloat(ctx, "multiplier");
						RagdollConfig cfg = RagdollConfig.get();
						cfg.deathImpulseMultiplier = mul;
						cfg.save();
						ok.send(ctx.getSource(), Component.translatable("kinetic_ragdoll.command.impulse", mul));
						return 1;
					})))
			.then(lit.create("blood")
				.then(lit.create("on").executes(ctx -> {
					RagdollConfig cfg = RagdollConfig.get();
					cfg.bloodEnabled = true;
					cfg.save();
					ok.send(ctx.getSource(), Component.translatable("kinetic_ragdoll.command.blood.enabled"));
					return 1;
				}))
				.then(lit.create("off").executes(ctx -> {
					RagdollConfig cfg = RagdollConfig.get();
					cfg.bloodEnabled = false;
					cfg.save();
					ok.send(ctx.getSource(), Component.translatable("kinetic_ragdoll.command.blood.disabled"));
					return 1;
				}))
				.then(lit.create("intensity")
					.then(arg.create("scale", FloatArgumentType.floatArg(0.1f, 3.0f))
						.executes(ctx -> {
							float scale = FloatArgumentType.getFloat(ctx, "scale");
							RagdollConfig cfg = RagdollConfig.get();
							cfg.bloodIntensity = scale;
							cfg.save();
							ok.send(ctx.getSource(), Component.translatable("kinetic_ragdoll.command.blood.intensity", scale));
							return 1;
						})))
				.then(lit.create("colors")
					.then(lit.create("realistic").executes(ctx -> {
						RagdollConfig cfg = RagdollConfig.get();
						cfg.realisticMobBloodColors = true;
						cfg.save();
						ok.send(ctx.getSource(), Component.translatable("kinetic_ragdoll.command.blood.colors.realistic"));
						return 1;
					}))
					.then(lit.create("red").executes(ctx -> {
						RagdollConfig cfg = RagdollConfig.get();
						cfg.realisticMobBloodColors = false;
						cfg.save();
						ok.send(ctx.getSource(), Component.translatable("kinetic_ragdoll.command.blood.colors.red"));
						return 1;
					})))
				.then(lit.create("combat")
					.then(lit.create("on").executes(ctx -> {
						RagdollConfig cfg = RagdollConfig.get();
						cfg.combatBloodEnabled = true;
						cfg.save();
						ok.send(ctx.getSource(), Component.translatable("kinetic_ragdoll.command.blood.combat.enabled"));
						return 1;
					}))
					.then(lit.create("off").executes(ctx -> {
						RagdollConfig cfg = RagdollConfig.get();
						cfg.combatBloodEnabled = false;
						cfg.save();
						ok.send(ctx.getSource(), Component.translatable("kinetic_ragdoll.command.blood.combat.disabled"));
						return 1;
					}))))
			.then(lit.create("gib")
				.then(lit.create("on").executes(ctx -> {
					RagdollConfig cfg = RagdollConfig.get();
					cfg.gibEnabled = true;
					cfg.save();
					ok.send(ctx.getSource(), Component.translatable("kinetic_ragdoll.command.gib.enabled"));
					return 1;
				}))
				.then(lit.create("off").executes(ctx -> {
					RagdollConfig cfg = RagdollConfig.get();
					cfg.gibEnabled = false;
					cfg.save();
					ok.send(ctx.getSource(), Component.translatable("kinetic_ragdoll.command.gib.disabled"));
					return 1;
				})))
			.then(lit.create("disarm")
				.then(lit.create("on").executes(ctx -> {
					RagdollConfig cfg = RagdollConfig.get();
					cfg.disarmOnDeath = true;
					cfg.save();
					ok.send(ctx.getSource(), Component.translatable("kinetic_ragdoll.command.disarm.enabled"));
					return 1;
				}))
				.then(lit.create("off").executes(ctx -> {
					RagdollConfig cfg = RagdollConfig.get();
					cfg.disarmOnDeath = false;
					cfg.save();
					ok.send(ctx.getSource(), Component.translatable("kinetic_ragdoll.command.disarm.disabled"));
					return 1;
				})))
			.then(lit.create("arrows")
				.then(lit.create("on").executes(ctx -> {
					RagdollConfig cfg = RagdollConfig.get();
					cfg.stuckArrowsEnabled = true;
					cfg.save();
					ok.send(ctx.getSource(), Component.translatable("kinetic_ragdoll.command.arrows.enabled"));
					return 1;
				}))
				.then(lit.create("off").executes(ctx -> {
					RagdollConfig cfg = RagdollConfig.get();
					cfg.stuckArrowsEnabled = false;
					cfg.save();
					ok.send(ctx.getSource(), Component.translatable("kinetic_ragdoll.command.arrows.disabled"));
					return 1;
				})))
		);
	}
}
