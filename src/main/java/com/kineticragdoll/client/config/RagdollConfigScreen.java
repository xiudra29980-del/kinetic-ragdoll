package com.kineticragdoll.client.config;

import com.kineticragdoll.client.ragdoll.RagdollManager;
import com.kineticragdoll.physics.PhysicsConfig;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Supplier;
//? if <1.21.11 {
/*import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.components.StringWidget;*/
//?}
//? if <1.21 {
/*import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;*/
//?}
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
//? if >=1.21 {
import net.minecraft.client.gui.screens.options.OptionsSubScreen;
//?}
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
//? if >=1.21.11 {
import org.jspecify.annotations.Nullable;
//?} else {
/*import org.jetbrains.annotations.Nullable;*/
//?}

/**
 * Native vanilla-styled settings menu for Kinetic Ragdoll, accessible via hotkey (K),
 * /ragdoll command, or Mod Menu's configuration button.
 */
//? if >=1.21 {
public final class RagdollConfigScreen extends OptionsSubScreen {
	private final List<Runnable> syncCallbacks = new ArrayList<>();

	public RagdollConfigScreen(@Nullable Screen lastScreen) {
		super(lastScreen, Minecraft.getInstance().options, Component.translatable("kinetic_ragdoll.screen.title"));
	}

	@Override
	protected void addOptions() {
//?} else {
/*public final class RagdollConfigScreen extends Screen {
	private final @Nullable Screen lastScreen;
	private final List<Runnable> syncCallbacks = new ArrayList<>();
	private @Nullable WidgetList list;

	public RagdollConfigScreen(@Nullable Screen lastScreen) {
		super(Component.translatable("kinetic_ragdoll.screen.title"));
		this.lastScreen = lastScreen;
	}

	@Override
	protected void init() {
		this.list = new WidgetList(this.minecraft, this.width, this.height, 32, this.height - 32, 25);
		addOptions();
		this.addRenderableWidget(this.list);
		this.addRenderableWidget(
			Button.builder(CommonComponents.GUI_DONE, btn -> onClose())
				.bounds(this.width / 2 - 100, this.height - 26, 200, 20)
				.build()
		);
	}

	private void addOptions() {*/
//?}
		if (this.list == null) {
			return;
		}
		this.syncCallbacks.clear();
		RagdollConfig cfg = RagdollConfig.get();

		// Section 1: Core Physics & Presets
		addSectionHeader("kinetic_ragdoll.screen.section.physics");
		this.list.addSmall(
			boolButton("kinetic_ragdoll.option.enabled", () -> cfg.enabled, val -> {
				cfg.enabled = val;
				if (!val) {
					RagdollManager.getInstance().clearAll();
				}
			}),
			presetButton(cfg)
		);
		this.list.addSmall(
			floatSlider("kinetic_ragdoll.option.lifetime", 2.0, 300.0, 1.0, "%.0fs", () -> (double) cfg.corpseLifetimeSeconds, val -> cfg.corpseLifetimeSeconds = val.floatValue()),
			floatSlider("kinetic_ragdoll.option.max_ragdolls", 4.0, 128.0, 2.0, "%.0f", () -> (double) cfg.maxActiveRagdolls, val -> cfg.maxActiveRagdolls = (int) Math.round(val))
		);
		this.list.addSmall(
			floatSlider("kinetic_ragdoll.option.impulse", 0.2, 4.0, 0.05, "%.2fx", () -> (double) cfg.deathImpulseMultiplier, val -> cfg.deathImpulseMultiplier = val.floatValue()),
			floatSlider("kinetic_ragdoll.option.gravity", -45.0, -8.0, 0.5, "%.1f", () -> (double) cfg.gravity, val -> cfg.gravity = val.floatValue())
		);
		this.list.addSmall(
			floatSlider("kinetic_ragdoll.option.euphoria_duration", 0.0, 2.0, 0.05, "%.2fs", () -> (double) cfg.euphoriaDuration, val -> cfg.euphoriaDuration = val.floatValue()),
			floatSlider("kinetic_ragdoll.option.muscle_tone", 0.0, 1.0, 0.02, "%.0f%%", () -> (double) cfg.initialMuscleTone, val -> cfg.initialMuscleTone = val.floatValue(), true)
		);
		this.list.addSmall(
			floatSlider("kinetic_ragdoll.option.ground_friction", 0.2, 2.5, 0.05, "%.2fx", () -> (double) cfg.groundFrictionScale, val -> cfg.groundFrictionScale = val.floatValue()),
			floatSlider("kinetic_ragdoll.option.joint_stiffness", 0.0, 0.5, 0.01, "%.2f", () -> (double) cfg.residualJointStiffness, val -> cfg.residualJointStiffness = val.floatValue())
		);
		this.list.addSmall(
			boolButton("kinetic_ragdoll.option.suppress_poof", () -> cfg.suppressDeathPoof, val -> cfg.suppressDeathPoof = val),
			boolButton("kinetic_ragdoll.option.disable_red_overlay", () -> cfg.disableDeathRedOverlay, val -> cfg.disableDeathRedOverlay = val)
		);
		this.list.addSmall(
			boolButton("kinetic_ragdoll.option.active_stagger", () -> cfg.activeStaggerEnabled, val -> cfg.activeStaggerEnabled = val),
			floatSlider("kinetic_ragdoll.option.active_stagger_chance", 0.0, 1.0, 0.02, "%.0f%%", () -> (double) cfg.activeStaggerChance, val -> cfg.activeStaggerChance = val.floatValue(), true)
		);
		this.list.addSmall(
			floatSlider("kinetic_ragdoll.option.active_stagger_duration", 0.5, 2.5, 0.05, "%.2fs", () -> (double) cfg.activeStaggerDuration, val -> cfg.activeStaggerDuration = val.floatValue()),
			boolButton("kinetic_ragdoll.option.spider_curl", () -> cfg.spiderDeathCurlEnabled, val -> cfg.spiderDeathCurlEnabled = val)
		);
		this.list.addSmall(
			boolButton("kinetic_ragdoll.option.skeleton_collapse", () -> cfg.skeletonCollapseEnabled, val -> cfg.skeletonCollapseEnabled = val),
			floatSlider("kinetic_ragdoll.option.skeleton_collapse_chance", 0.0, 1.0, 0.05, "%.0f%%", () -> (double) cfg.skeletonCollapseChance, val -> cfg.skeletonCollapseChance = val.floatValue(), true)
		);
		this.list.addSmall(
			boolButton("kinetic_ragdoll.option.heavy_weapon_launch", () -> cfg.heavyWeaponLaunchEnabled, val -> cfg.heavyWeaponLaunchEnabled = val),
			boolButton("kinetic_ragdoll.option.lava_burn", () -> cfg.lavaBurnEnabled, val -> cfg.lavaBurnEnabled = val)
		);

		// Section 2: Blood Mist, Pools & Half-Life Gibbing
		addSectionHeader("kinetic_ragdoll.screen.section.blood_gib");
		this.list.addSmall(
			boolButton("kinetic_ragdoll.option.blood_enabled", () -> cfg.bloodEnabled, val -> cfg.bloodEnabled = val),
			boolButton("kinetic_ragdoll.option.combat_blood", () -> cfg.combatBloodEnabled, val -> cfg.combatBloodEnabled = val)
		);
		this.list.addSmall(
			boolButton("kinetic_ragdoll.option.blood_mist", () -> cfg.bloodMistEnabled, val -> cfg.bloodMistEnabled = val),
			boolButton("kinetic_ragdoll.option.blood_pools", () -> cfg.bloodPoolEnabled, val -> cfg.bloodPoolEnabled = val)
		);
		this.list.addSmall(
			floatSlider("kinetic_ragdoll.option.blood_intensity", 0.1, 3.0, 0.1, "%.1fx", () -> (double) cfg.bloodIntensity, val -> cfg.bloodIntensity = val.floatValue()),
			bloodColorButton(cfg)
		);
		this.list.addSmall(
			floatSlider("kinetic_ragdoll.option.blood_pool_radius", 0.2, 1.5, 0.05, "%.2f", () -> (double) cfg.bloodPoolMaxRadius, val -> cfg.bloodPoolMaxRadius = val.floatValue()),
			floatSlider("kinetic_ragdoll.option.blood_bleed_duration", 0.8, 15.0, 0.2, "%.1fs", () -> (double) cfg.bloodBleedDurationSeconds, val -> cfg.bloodBleedDurationSeconds = val.floatValue())
		);
		this.list.addSmall(
			boolButton("kinetic_ragdoll.option.gib_enabled", () -> cfg.gibEnabled, val -> cfg.gibEnabled = val),
			floatSlider("kinetic_ragdoll.option.gib_bash_hits", 1.0, 10.0, 1.0, "%.0f", () -> (double) cfg.gibBashHitsRequired, val -> cfg.gibBashHitsRequired = (int) Math.round(val))
		);
		this.list.addSmall(
			floatSlider("kinetic_ragdoll.option.gib_explosion_dist", 1.5, 10.0, 0.2, "%.1fm", () -> (double) cfg.gibExplosionMaxDist, val -> cfg.gibExplosionMaxDist = val.floatValue()),
			boolButton("kinetic_ragdoll.option.wound_decals", () -> cfg.woundDecalsEnabled, val -> cfg.woundDecalsEnabled = val)
		);

		// Section 3: Interactions, Weapons, Arrows & Audio
		addSectionHeader("kinetic_ragdoll.screen.section.interactions");
		this.list.addSmall(
			boolButton("kinetic_ragdoll.option.disarm_enabled", () -> cfg.disarmOnDeath, val -> cfg.disarmOnDeath = val),
			floatSlider("kinetic_ragdoll.option.disarm_chance", 0.0, 1.0, 0.05, "%.0f%%", () -> (double) cfg.disarmChance, val -> cfg.disarmChance = val.floatValue(), true)
		);
		this.list.addSmall(
			boolButton("kinetic_ragdoll.option.stuck_arrows", () -> cfg.stuckArrowsEnabled, val -> cfg.stuckArrowsEnabled = val),
			boolButton("kinetic_ragdoll.option.impact_sounds", () -> cfg.impactSounds, val -> cfg.impactSounds = val)
		);
		this.list.addSmall(
			boolButton("kinetic_ragdoll.option.wall_pin_enabled", () -> cfg.wallPinEnabled, val -> cfg.wallPinEnabled = val),
			floatSlider("kinetic_ragdoll.option.wall_pin_dist", 0.8, 5.0, 0.2, "%.1fm", () -> (double) cfg.wallPinMaxDist, val -> cfg.wallPinMaxDist = val.floatValue())
		);
		this.list.addSmall(
			boolButton("kinetic_ragdoll.option.corpse_grab", () -> cfg.corpseGrabEnabled, val -> cfg.corpseGrabEnabled = val),
			floatSlider("kinetic_ragdoll.option.corpse_grab_strength", 0.5, 2.0, 0.05, "%.2fx", () -> (double) cfg.corpseGrabStrength, val -> cfg.corpseGrabStrength = val.floatValue())
		);
		this.list.addSmall(
			boolButton("kinetic_ragdoll.option.push_corpses", () -> cfg.playerPushCorpses, val -> cfg.playerPushCorpses = val),
			boolButton("kinetic_ragdoll.option.corpse_melee", () -> cfg.corpseMeleeInteraction, val -> cfg.corpseMeleeInteraction = val)
		);
		this.list.addSmall(
			boolButton("kinetic_ragdoll.option.corpse_explosion", () -> cfg.corpseExplosionInteraction, val -> cfg.corpseExplosionInteraction = val),
			boolButton("kinetic_ragdoll.option.ragdoll_players", () -> cfg.ragdollPlayers, val -> cfg.ragdollPlayers = val)
		);

		// Section 4: Utilities
		addSectionHeader("kinetic_ragdoll.screen.section.actions");
		Button clearBtn = Button.builder(
			Component.translatable("kinetic_ragdoll.action.clear"),
			btn -> RagdollManager.getInstance().clearAll()
		).width(150).build();
		Button resetBtn = Button.builder(
			Component.translatable("kinetic_ragdoll.action.reset"),
			btn -> {
				cfg.resetToDefaults();
				syncAll();
			}
		).width(150).build();
		this.list.addSmall(clearBtn, resetBtn);
	}

	//? if <1.21 {
	/*@Override
	public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
		this.renderBackground(guiGraphics);
		super.render(guiGraphics, mouseX, mouseY, partialTick);
		guiGraphics.drawCenteredString(this.font, this.title, this.width / 2, 12, 0xFFFFFF);
	}*/
	//?}

	@Override
	public void onClose() {
		RagdollConfig.get().save();
		//? if >=1.21 {
		super.onClose();
		//?} else {
		/*if (this.minecraft != null) {
			this.minecraft.setScreen(this.lastScreen);
		}*/
		//?}
	}

	private void addSectionHeader(String translationKey) {
		if (this.list == null) {
			return;
		}
		//? if >=1.21.11 {
		this.list.addHeader(Component.translatable(translationKey));
		//?} else {
		/*Component label = Component.translatable(translationKey).withStyle(ChatFormatting.YELLOW, ChatFormatting.BOLD);
		StringWidget header = new StringWidget(310, 20, label, Minecraft.getInstance().font).alignCenter();
		this.list.addSmall(header, null);*/
		//?}
	}

	private void syncAll() {
		for (int i = 0; i < this.syncCallbacks.size(); i++) {
			this.syncCallbacks.get(i).run();
		}
	}

	private CycleButton<Boolean> boolButton(String key, Supplier<Boolean> getter, Consumer<Boolean> setter) {
		//? if >=1.21 {
		CycleButton<Boolean> button = CycleButton.onOffBuilder(getter.get())
			.create(Component.translatable(key), (btn, val) -> {
				setter.accept(val);
				RagdollConfig.get().save();
			});
		//?} else {
		/*CycleButton<Boolean> button = CycleButton.onOffBuilder(getter.get())
			.create(0, 0, 150, 20, Component.translatable(key), (btn, val) -> {
				setter.accept(val);
				RagdollConfig.get().save();
			});*/
		//?}
		this.syncCallbacks.add(() -> button.setValue(getter.get()));
		return button;
	}

	private CycleButton<PhysicsConfig.Preset> presetButton(RagdollConfig cfg) {
		//? if >=1.21.11 {
		CycleButton<PhysicsConfig.Preset> button = CycleButton.<PhysicsConfig.Preset>builder(
				preset -> Component.translatable("kinetic_ragdoll.preset." + preset.name().toLowerCase(Locale.ROOT)),
				() -> cfg.preset
			)
			.withValues(PhysicsConfig.Preset.values())
			.withTooltip(preset -> Tooltip.create(Component.translatable("kinetic_ragdoll.preset." + preset.name().toLowerCase(Locale.ROOT) + ".tip")))
			.create(Component.translatable("kinetic_ragdoll.option.preset"), (btn, val) -> {
				cfg.applyPreset(val);
				syncAll();
			});
		//?} else if >=1.21 {
		/*CycleButton<PhysicsConfig.Preset> button = CycleButton.<PhysicsConfig.Preset>builder(
				preset -> Component.translatable("kinetic_ragdoll.preset." + preset.name().toLowerCase(Locale.ROOT))
			)
			.withValues(PhysicsConfig.Preset.values())
			.withInitialValue(cfg.preset)
			.withTooltip(preset -> Tooltip.create(Component.translatable("kinetic_ragdoll.preset." + preset.name().toLowerCase(Locale.ROOT) + ".tip")))
			.create(Component.translatable("kinetic_ragdoll.option.preset"), (btn, val) -> {
				cfg.applyPreset(val);
				syncAll();
			});*/
		//?} else {
		/*CycleButton<PhysicsConfig.Preset> button = CycleButton.<PhysicsConfig.Preset>builder(
				preset -> Component.translatable("kinetic_ragdoll.preset." + preset.name().toLowerCase(Locale.ROOT))
			)
			.withValues(PhysicsConfig.Preset.values())
			.withInitialValue(cfg.preset)
			.withTooltip(preset -> Tooltip.create(Component.translatable("kinetic_ragdoll.preset." + preset.name().toLowerCase(Locale.ROOT) + ".tip")))
			.create(0, 0, 150, 20, Component.translatable("kinetic_ragdoll.option.preset"), (btn, val) -> {
				cfg.applyPreset(val);
				syncAll();
			});*/
		//?}
		this.syncCallbacks.add(() -> button.setValue(cfg.preset));
		return button;
	}

	private CycleButton<Boolean> bloodColorButton(RagdollConfig cfg) {
		//? if >=1.21.11 {
		CycleButton<Boolean> button = CycleButton.booleanBuilder(
				Component.translatable("kinetic_ragdoll.option.blood_colors.realistic"),
				Component.translatable("kinetic_ragdoll.option.blood_colors.red"),
				cfg.realisticMobBloodColors
			)
			.create(Component.translatable("kinetic_ragdoll.option.blood_colors"), (btn, val) -> {
				cfg.realisticMobBloodColors = val;
				cfg.save();
			});
		//?} else if >=1.21 {
		/*CycleButton<Boolean> button = CycleButton.booleanBuilder(
				Component.translatable("kinetic_ragdoll.option.blood_colors.realistic"),
				Component.translatable("kinetic_ragdoll.option.blood_colors.red")
			)
			.withInitialValue(cfg.realisticMobBloodColors)
			.create(Component.translatable("kinetic_ragdoll.option.blood_colors"), (btn, val) -> {
				cfg.realisticMobBloodColors = val;
				cfg.save();
			});*/
		//?} else {
		/*CycleButton<Boolean> button = CycleButton.booleanBuilder(
				Component.translatable("kinetic_ragdoll.option.blood_colors.realistic"),
				Component.translatable("kinetic_ragdoll.option.blood_colors.red")
			)
			.withInitialValue(cfg.realisticMobBloodColors)
			.create(0, 0, 150, 20, Component.translatable("kinetic_ragdoll.option.blood_colors"), (btn, val) -> {
				cfg.realisticMobBloodColors = val;
				cfg.save();
			});*/
		//?}
		this.syncCallbacks.add(() -> button.setValue(cfg.realisticMobBloodColors));
		return button;
	}

	private RagdollSlider floatSlider(
		String key,
		double min,
		double max,
		double step,
		String pattern,
		Supplier<Double> getter,
		Consumer<Double> setter
	) {
		return floatSlider(key, min, max, step, pattern, getter, setter, false);
	}

	private RagdollSlider floatSlider(
		String key,
		double min,
		double max,
		double step,
		String pattern,
		Supplier<Double> getter,
		Consumer<Double> setter,
		boolean percentScale
	) {
		RagdollSlider slider = new RagdollSlider(key, min, max, step, pattern, getter, setter, percentScale);
		this.syncCallbacks.add(slider::syncFromConfig);
		return slider;
	}

	//? if <1.21 {
	/*private static final class WidgetList extends ContainerObjectSelectionList<WidgetList.Row> {
		WidgetList(Minecraft minecraft, int width, int height, int y0, int y1, int itemHeight) {
			super(minecraft, width, height, y0, y1, itemHeight);
			this.centerListVertically = false;
		}

		void addSmall(AbstractWidget left, @Nullable AbstractWidget right) {
			this.addEntry(new Row(left, right));
		}

		@Override
		public int getRowWidth() {
			return 310;
		}

		@Override
		protected int getScrollbarPosition() {
			return this.width / 2 + 165;
		}

		private static final class Row extends ContainerObjectSelectionList.Entry<Row> {
			private final List<AbstractWidget> children = new ArrayList<>(2);
			private final AbstractWidget left;
			private final @Nullable AbstractWidget right;

			Row(AbstractWidget left, @Nullable AbstractWidget right) {
				this.left = left;
				this.children.add(left);
				this.right = right;
				if (right != null) {
					this.children.add(right);
				}
			}

			@Override
			public void render(
				GuiGraphics guiGraphics,
				int index,
				int top,
				int leftX,
				int width,
				int height,
				int mouseX,
				int mouseY,
				boolean hovered,
				float partialTick
			) {
				if (this.right == null && this.left.getWidth() > 200) {
					this.left.setX(leftX + (width - this.left.getWidth()) / 2);
				} else {
					this.left.setX(leftX);
				}
				this.left.setY(top);
				this.left.render(guiGraphics, mouseX, mouseY, partialTick);

				if (this.right != null) {
					this.right.setX(leftX + 160);
					this.right.setY(top);
					this.right.render(guiGraphics, mouseX, mouseY, partialTick);
				}
			}

			@Override
			public List<? extends GuiEventListener> children() {
				return this.children;
			}

			@Override
			public List<? extends NarratableEntry> narratables() {
				return this.children;
			}
		}
	}*/
	//?}

	private static final class RagdollSlider extends AbstractSliderButton {
		private final String translationKey;
		private final double min;
		private final double max;
		private final double step;
		private final String pattern;
		private final Supplier<Double> getter;
		private final Consumer<Double> setter;
		private final boolean percentScale;

		RagdollSlider(
			String translationKey,
			double min,
			double max,
			double step,
			String pattern,
			Supplier<Double> getter,
			Consumer<Double> setter,
			boolean percentScale
		) {
			super(0, 0, 150, 20, CommonComponents.EMPTY, Mth.clamp((getter.get() - min) / (max - min), 0.0, 1.0));
			this.translationKey = translationKey;
			this.min = min;
			this.max = max;
			this.step = step;
			this.pattern = pattern;
			this.getter = getter;
			this.setter = setter;
			this.percentScale = percentScale;
			this.updateMessage();
		}

		void syncFromConfig() {
			this.value = Mth.clamp((this.getter.get() - this.min) / (this.max - this.min), 0.0, 1.0);
			this.updateMessage();
		}

		private double quantizedValue() {
			double raw = this.min + this.value * (this.max - this.min);
			double snapped = Math.round(raw / this.step) * this.step;
			return Mth.clamp(snapped, this.min, this.max);
		}

		@Override
		protected void updateMessage() {
			double v = quantizedValue();
			double displayed = this.percentScale ? v * 100.0 : v;
			String formatted = String.format(Locale.ROOT, this.pattern, displayed);
			this.setMessage(Component.translatable(this.translationKey, formatted));
		}

		@Override
		protected void applyValue() {
			this.setter.accept(quantizedValue());
			RagdollConfig.get().save();
		}
	}
}
