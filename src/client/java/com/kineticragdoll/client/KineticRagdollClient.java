package com.kineticragdoll.client;

import com.kineticragdoll.KineticRagdollMod;
import com.kineticragdoll.client.config.RagdollConfig;
import com.kineticragdoll.client.config.RagdollConfigScreen;
import com.kineticragdoll.client.ragdoll.RagdollManager;
import com.kineticragdoll.physics.PhysicsConfig;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraftforge.client.ConfigScreenHandler;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModLoadingContext;
import org.lwjgl.glfw.GLFW;

public class KineticRagdollClient {
	private static KeyMapping openMenuKey;
	private static boolean pendingOpenConfigScreen;
	private static ClientLevel lastWorld;

	public static void init(IEventBus modEventBus) {
		RagdollConfig.get();

		openMenuKey = new KeyMapping(
			"key.kinetic_ragdoll.open_menu",
			GLFW.GLFW_KEY_K,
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
	}

	private static void onClientTick(TickEvent.ClientTickEvent event) {
		if (event.phase != TickEvent.Phase.END) {
			return;
		}
		Minecraft client = Minecraft.getInstance();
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
		event.getDispatcher().register(Commands.literal("ragdoll")
			.executes(ctx -> {
				pendingOpenConfigScreen = true;
				return 1;
			})
			.then(Commands.literal("menu")
				.executes(ctx -> {
					pendingOpenConfigScreen = true;
					return 1;
				}))
			.then(Commands.literal("gui")
				.executes(ctx -> {
					pendingOpenConfigScreen = true;
					return 1;
				}))
			.then(Commands.literal("toggle")
				.executes(ctx -> {
					RagdollConfig cfg = RagdollConfig.get();
					cfg.enabled = !cfg.enabled;
					cfg.save();
					if (!cfg.enabled) {
						RagdollManager.getInstance().clearAll();
					}
					ctx.getSource().sendSuccess(() -> Component.translatable(
						cfg.enabled ? "kinetic_ragdoll.command.toggle.enabled" : "kinetic_ragdoll.command.toggle.disabled"
					), false);
					return 1;
				}))
			.then(Commands.literal("clear")
				.executes(ctx -> {
					int count = RagdollManager.getInstance().getActiveCount();
					RagdollManager.getInstance().clearAll();
					ctx.getSource().sendSuccess(() -> Component.translatable("kinetic_ragdoll.command.clear", count), false);
					return 1;
				}))
			.then(Commands.literal("reload")
				.executes(ctx -> {
					RagdollConfig cfg = RagdollConfig.reload();
					ctx.getSource().sendSuccess(() -> Component.translatable("kinetic_ragdoll.command.reload", cfg.preset.name()), false);
					return 1;
				}))
			.then(Commands.literal("preset")
				.then(Commands.argument("name", StringArgumentType.word())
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
							ctx.getSource().sendSuccess(() -> Component.translatable("kinetic_ragdoll.command.preset.set", preset.name()), false);
							return 1;
						} catch (IllegalArgumentException e) {
							ctx.getSource().sendFailure(Component.translatable("kinetic_ragdoll.command.preset.unknown"));
							return 0;
						}
					})))
			.then(Commands.literal("lifetime")
				.then(Commands.argument("seconds", FloatArgumentType.floatArg(2.0f, 300.0f))
					.executes(ctx -> {
						float sec = FloatArgumentType.getFloat(ctx, "seconds");
						RagdollConfig cfg = RagdollConfig.get();
						cfg.corpseLifetimeSeconds = sec;
						cfg.save();
						ctx.getSource().sendSuccess(() -> Component.translatable("kinetic_ragdoll.command.lifetime", sec), false);
						return 1;
					})))
			.then(Commands.literal("impulse")
				.then(Commands.argument("multiplier", FloatArgumentType.floatArg(0.2f, 4.0f))
					.executes(ctx -> {
						float mul = FloatArgumentType.getFloat(ctx, "multiplier");
						RagdollConfig cfg = RagdollConfig.get();
						cfg.deathImpulseMultiplier = mul;
						cfg.save();
						ctx.getSource().sendSuccess(() -> Component.translatable("kinetic_ragdoll.command.impulse", mul), false);
						return 1;
					})))
			.then(Commands.literal("blood")
				.then(Commands.literal("on")
					.executes(ctx -> {
						RagdollConfig cfg = RagdollConfig.get();
						cfg.bloodEnabled = true;
						cfg.save();
						ctx.getSource().sendSuccess(() -> Component.translatable("kinetic_ragdoll.command.blood.enabled"), false);
						return 1;
					}))
				.then(Commands.literal("off")
					.executes(ctx -> {
						RagdollConfig cfg = RagdollConfig.get();
						cfg.bloodEnabled = false;
						cfg.save();
						ctx.getSource().sendSuccess(() -> Component.translatable("kinetic_ragdoll.command.blood.disabled"), false);
						return 1;
					}))
				.then(Commands.literal("intensity")
					.then(Commands.argument("scale", FloatArgumentType.floatArg(0.1f, 3.0f))
						.executes(ctx -> {
							float scale = FloatArgumentType.getFloat(ctx, "scale");
							RagdollConfig cfg = RagdollConfig.get();
							cfg.bloodIntensity = scale;
							cfg.save();
							ctx.getSource().sendSuccess(() -> Component.translatable("kinetic_ragdoll.command.blood.intensity", scale), false);
							return 1;
						})))
				.then(Commands.literal("colors")
					.then(Commands.literal("realistic")
						.executes(ctx -> {
							RagdollConfig cfg = RagdollConfig.get();
							cfg.realisticMobBloodColors = true;
							cfg.save();
							ctx.getSource().sendSuccess(() -> Component.translatable("kinetic_ragdoll.command.blood.colors.realistic"), false);
							return 1;
						}))
					.then(Commands.literal("red")
						.executes(ctx -> {
							RagdollConfig cfg = RagdollConfig.get();
							cfg.realisticMobBloodColors = false;
							cfg.save();
							ctx.getSource().sendSuccess(() -> Component.translatable("kinetic_ragdoll.command.blood.colors.red"), false);
							return 1;
						})))
				.then(Commands.literal("combat")
					.then(Commands.literal("on")
						.executes(ctx -> {
							RagdollConfig cfg = RagdollConfig.get();
							cfg.combatBloodEnabled = true;
							cfg.save();
							ctx.getSource().sendSuccess(() -> Component.translatable("kinetic_ragdoll.command.blood.combat.enabled"), false);
							return 1;
						}))
					.then(Commands.literal("off")
						.executes(ctx -> {
							RagdollConfig cfg = RagdollConfig.get();
							cfg.combatBloodEnabled = false;
							cfg.save();
							ctx.getSource().sendSuccess(() -> Component.translatable("kinetic_ragdoll.command.blood.combat.disabled"), false);
							return 1;
						}))))
			.then(Commands.literal("gib")
				.then(Commands.literal("on")
					.executes(ctx -> {
						RagdollConfig cfg = RagdollConfig.get();
						cfg.gibEnabled = true;
						cfg.save();
						ctx.getSource().sendSuccess(() -> Component.translatable("kinetic_ragdoll.command.gib.enabled"), false);
						return 1;
					}))
				.then(Commands.literal("off")
					.executes(ctx -> {
						RagdollConfig cfg = RagdollConfig.get();
						cfg.gibEnabled = false;
						cfg.save();
						ctx.getSource().sendSuccess(() -> Component.translatable("kinetic_ragdoll.command.gib.disabled"), false);
						return 1;
					})))
			.then(Commands.literal("disarm")
				.then(Commands.literal("on")
					.executes(ctx -> {
						RagdollConfig cfg = RagdollConfig.get();
						cfg.disarmOnDeath = true;
						cfg.save();
						ctx.getSource().sendSuccess(() -> Component.translatable("kinetic_ragdoll.command.disarm.enabled"), false);
						return 1;
					}))
				.then(Commands.literal("off")
					.executes(ctx -> {
						RagdollConfig cfg = RagdollConfig.get();
						cfg.disarmOnDeath = false;
						cfg.save();
						ctx.getSource().sendSuccess(() -> Component.translatable("kinetic_ragdoll.command.disarm.disabled"), false);
						return 1;
					})))
			.then(Commands.literal("arrows")
				.then(Commands.literal("on")
					.executes(ctx -> {
						RagdollConfig cfg = RagdollConfig.get();
						cfg.stuckArrowsEnabled = true;
						cfg.save();
						ctx.getSource().sendSuccess(() -> Component.translatable("kinetic_ragdoll.command.arrows.enabled"), false);
						return 1;
					}))
				.then(Commands.literal("off")
					.executes(ctx -> {
						RagdollConfig cfg = RagdollConfig.get();
						cfg.stuckArrowsEnabled = false;
						cfg.save();
						ctx.getSource().sendSuccess(() -> Component.translatable("kinetic_ragdoll.command.arrows.disabled"), false);
						return 1;
					})))
		);
	}
}
