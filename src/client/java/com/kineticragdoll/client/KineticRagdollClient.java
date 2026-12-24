package com.kineticragdoll.client;

import com.kineticragdoll.KineticRagdollMod;
import com.kineticragdoll.client.config.RagdollConfig;
import com.kineticragdoll.client.config.RagdollConfigScreen;
import com.kineticragdoll.client.ragdoll.RagdollManager;
import com.kineticragdoll.physics.PhysicsConfig;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

public class KineticRagdollClient implements ClientModInitializer {
	private static KeyMapping openMenuKey;
	private static boolean pendingOpenConfigScreen;
	private static ClientLevel lastWorld;

	@Override
	public void onInitializeClient() {
		RagdollConfig.get();

		openMenuKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
			"key.kinetic_ragdoll.open_menu",
			GLFW.GLFW_KEY_K,
			"key.category.kinetic_ragdoll.main"
		));

		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			if (pendingOpenConfigScreen && client.screen == null) {
				pendingOpenConfigScreen = false;
				client.setScreen(new RagdollConfigScreen(null));
				return;
			}
			while (openMenuKey.consumeClick()) {
				if (client.screen == null) {
					client.setScreen(new RagdollConfigScreen(null));
				}
			}
		});

		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) ->
			client.execute(() -> {
				lastWorld = null;
				RagdollManager.getInstance().clearAll();
			})
		);

		WorldRenderEvents.BEFORE_ENTITIES.register(context -> {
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

		registerCommands();
		KineticRagdollMod.LOGGER.info("Kinetic Ragdoll client initialized (Preset: {})", RagdollConfig.get().preset);
	}

	private static void registerCommands() {
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
			dispatcher.register(ClientCommandManager.literal("ragdoll")
				.executes(ctx -> {
					pendingOpenConfigScreen = true;
					return 1;
				})
				.then(ClientCommandManager.literal("menu")
					.executes(ctx -> {
						pendingOpenConfigScreen = true;
						return 1;
					}))
				.then(ClientCommandManager.literal("gui")
					.executes(ctx -> {
						pendingOpenConfigScreen = true;
						return 1;
					}))
				.then(ClientCommandManager.literal("toggle")
					.executes(ctx -> {
						RagdollConfig cfg = RagdollConfig.get();
						cfg.enabled = !cfg.enabled;
						cfg.save();
						if (!cfg.enabled) {
							RagdollManager.getInstance().clearAll();
						}
						ctx.getSource().sendFeedback(Component.translatable(
							cfg.enabled ? "kinetic_ragdoll.command.toggle.enabled" : "kinetic_ragdoll.command.toggle.disabled"
						));
						return 1;
					}))
				.then(ClientCommandManager.literal("clear")
					.executes(ctx -> {
						int count = RagdollManager.getInstance().getActiveCount();
						RagdollManager.getInstance().clearAll();
						ctx.getSource().sendFeedback(Component.translatable("kinetic_ragdoll.command.clear", count));
						return 1;
					}))
				.then(ClientCommandManager.literal("reload")
					.executes(ctx -> {
						RagdollConfig cfg = RagdollConfig.reload();
						ctx.getSource().sendFeedback(Component.translatable("kinetic_ragdoll.command.reload", cfg.preset.name()));
						return 1;
					}))
				.then(ClientCommandManager.literal("preset")
					.then(ClientCommandManager.argument("name", StringArgumentType.word())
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
								ctx.getSource().sendFeedback(Component.translatable("kinetic_ragdoll.command.preset.set", preset.name()));
								return 1;
							} catch (IllegalArgumentException e) {
								ctx.getSource().sendError(Component.translatable("kinetic_ragdoll.command.preset.unknown"));
								return 0;
							}
						})))
				.then(ClientCommandManager.literal("lifetime")
					.then(ClientCommandManager.argument("seconds", FloatArgumentType.floatArg(2.0f, 300.0f))
						.executes(ctx -> {
							float sec = FloatArgumentType.getFloat(ctx, "seconds");
							RagdollConfig cfg = RagdollConfig.get();
							cfg.corpseLifetimeSeconds = sec;
							cfg.save();
							ctx.getSource().sendFeedback(Component.translatable("kinetic_ragdoll.command.lifetime", sec));
							return 1;
						})))
				.then(ClientCommandManager.literal("impulse")
					.then(ClientCommandManager.argument("multiplier", FloatArgumentType.floatArg(0.2f, 4.0f))
						.executes(ctx -> {
							float mul = FloatArgumentType.getFloat(ctx, "multiplier");
							RagdollConfig cfg = RagdollConfig.get();
							cfg.deathImpulseMultiplier = mul;
							cfg.save();
							ctx.getSource().sendFeedback(Component.translatable("kinetic_ragdoll.command.impulse", mul));
							return 1;
						})))
				.then(ClientCommandManager.literal("blood")
					.then(ClientCommandManager.literal("on")
						.executes(ctx -> {
							RagdollConfig cfg = RagdollConfig.get();
							cfg.bloodEnabled = true;
							cfg.save();
							ctx.getSource().sendFeedback(Component.translatable("kinetic_ragdoll.command.blood.enabled"));
							return 1;
						}))
					.then(ClientCommandManager.literal("off")
						.executes(ctx -> {
							RagdollConfig cfg = RagdollConfig.get();
							cfg.bloodEnabled = false;
							cfg.save();
							ctx.getSource().sendFeedback(Component.translatable("kinetic_ragdoll.command.blood.disabled"));
							return 1;
						}))
					.then(ClientCommandManager.literal("intensity")
						.then(ClientCommandManager.argument("scale", FloatArgumentType.floatArg(0.1f, 3.0f))
							.executes(ctx -> {
								float scale = FloatArgumentType.getFloat(ctx, "scale");
								RagdollConfig cfg = RagdollConfig.get();
								cfg.bloodIntensity = scale;
								cfg.save();
								ctx.getSource().sendFeedback(Component.translatable("kinetic_ragdoll.command.blood.intensity", scale));
								return 1;
							})))
					.then(ClientCommandManager.literal("colors")
						.then(ClientCommandManager.literal("realistic")
							.executes(ctx -> {
								RagdollConfig cfg = RagdollConfig.get();
								cfg.realisticMobBloodColors = true;
								cfg.save();
								ctx.getSource().sendFeedback(Component.translatable("kinetic_ragdoll.command.blood.colors.realistic"));
								return 1;
							}))
						.then(ClientCommandManager.literal("red")
							.executes(ctx -> {
								RagdollConfig cfg = RagdollConfig.get();
								cfg.realisticMobBloodColors = false;
								cfg.save();
								ctx.getSource().sendFeedback(Component.translatable("kinetic_ragdoll.command.blood.colors.red"));
								return 1;
							})))
					.then(ClientCommandManager.literal("combat")
						.then(ClientCommandManager.literal("on")
							.executes(ctx -> {
								RagdollConfig cfg = RagdollConfig.get();
								cfg.combatBloodEnabled = true;
								cfg.save();
								ctx.getSource().sendFeedback(Component.translatable("kinetic_ragdoll.command.blood.combat.enabled"));
								return 1;
							}))
						.then(ClientCommandManager.literal("off")
							.executes(ctx -> {
								RagdollConfig cfg = RagdollConfig.get();
								cfg.combatBloodEnabled = false;
								cfg.save();
								ctx.getSource().sendFeedback(Component.translatable("kinetic_ragdoll.command.blood.combat.disabled"));
								return 1;
							}))))
				.then(ClientCommandManager.literal("gib")
					.then(ClientCommandManager.literal("on")
						.executes(ctx -> {
							RagdollConfig cfg = RagdollConfig.get();
							cfg.gibEnabled = true;
							cfg.save();
							ctx.getSource().sendFeedback(Component.translatable("kinetic_ragdoll.command.gib.enabled"));
							return 1;
						}))
					.then(ClientCommandManager.literal("off")
						.executes(ctx -> {
							RagdollConfig cfg = RagdollConfig.get();
							cfg.gibEnabled = false;
							cfg.save();
							ctx.getSource().sendFeedback(Component.translatable("kinetic_ragdoll.command.gib.disabled"));
							return 1;
						})))
				.then(ClientCommandManager.literal("disarm")
					.then(ClientCommandManager.literal("on")
						.executes(ctx -> {
							RagdollConfig cfg = RagdollConfig.get();
							cfg.disarmOnDeath = true;
							cfg.save();
							ctx.getSource().sendFeedback(Component.translatable("kinetic_ragdoll.command.disarm.enabled"));
							return 1;
						}))
					.then(ClientCommandManager.literal("off")
						.executes(ctx -> {
							RagdollConfig cfg = RagdollConfig.get();
							cfg.disarmOnDeath = false;
							cfg.save();
							ctx.getSource().sendFeedback(Component.translatable("kinetic_ragdoll.command.disarm.disabled"));
							return 1;
						})))
				.then(ClientCommandManager.literal("arrows")
					.then(ClientCommandManager.literal("on")
						.executes(ctx -> {
							RagdollConfig cfg = RagdollConfig.get();
							cfg.stuckArrowsEnabled = true;
							cfg.save();
							ctx.getSource().sendFeedback(Component.translatable("kinetic_ragdoll.command.arrows.enabled"));
							return 1;
						}))
					.then(ClientCommandManager.literal("off")
						.executes(ctx -> {
							RagdollConfig cfg = RagdollConfig.get();
							cfg.stuckArrowsEnabled = false;
							cfg.save();
							ctx.getSource().sendFeedback(Component.translatable("kinetic_ragdoll.command.arrows.disabled"));
							return 1;
						})))
			)
		);
	}
}
