package com.kineticragdoll.client.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.kineticragdoll.KineticRagdollMod;
import com.kineticragdoll.physics.PhysicsConfig;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
//? if fabric {
import net.fabricmc.loader.api.FabricLoader;
//?} else if forge {
/*import net.minecraftforge.fml.loading.FMLPaths;
*///?} else if neoforge {
/*import net.neoforged.fml.loading.FMLPaths;
*///?}

public final class RagdollConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
//? if fabric {
	private static final Path CONFIG_PATH = FabricLoader.getInstance().getConfigDir().resolve("kinetic_ragdoll.json");
//?} else {
	/*private static final Path CONFIG_PATH = FMLPaths.CONFIGDIR.get().resolve("kinetic_ragdoll.json");
*///?}

	public boolean enabled = true;
	public PhysicsConfig.Preset preset = PhysicsConfig.Preset.GTA4_SOURCE;

	public float corpseLifetimeSeconds = 25.0f;
	public int maxActiveRagdolls = 32;

	public float gravity = -24.0f;
	public float euphoriaDuration = 0.65f;
	public float initialMuscleTone = 0.62f;
	public float residualJointStiffness = 0.13f;
	public float jointAngularDamping = 0.84f;
	public float groundFrictionScale = 1.00f;
	public float deathImpulseMultiplier = 1.15f;
	public boolean activeStaggerEnabled = true;
	public float activeStaggerChance = 0.32f;
	public float activeStaggerDuration = 1.35f;
	public boolean spiderDeathCurlEnabled = true;
	public boolean skeletonCollapseEnabled = true;
	public float skeletonCollapseChance = 0.75f;
	public boolean heavyWeaponLaunchEnabled = true;
	public boolean lavaBurnEnabled = true;

	public boolean suppressDeathPoof = true;
	public boolean disableDeathRedOverlay = true;
	public boolean playerPushCorpses = true;
	public boolean corpseGrabEnabled = true;
	public float corpseGrabStrength = 1.00f;
	public boolean corpseMeleeInteraction = true;
	public boolean corpseExplosionInteraction = true;
	public boolean impactSounds = true;
	public boolean ragdollPlayers = false;

	public boolean bloodEnabled = true;
	public boolean combatBloodEnabled = true;
	public boolean bloodMistEnabled = true;
	public boolean bloodPoolEnabled = true;
	public float bloodIntensity = 1.00f;
	public float bloodPoolMaxRadius = 0.68f;
	public float bloodBleedDurationSeconds = 4.80f;
	public boolean realisticMobBloodColors = true;
	public boolean woundDecalsEnabled = true;

	public boolean disarmOnDeath = true;
	public float disarmChance = 0.80f;
	public boolean stuckArrowsEnabled = true;
	public boolean wallPinEnabled = true;
	public float wallPinMaxDist = 2.60f;

	public boolean gibEnabled = true;
	public float gibExplosionMaxDist = 4.20f;
	public int gibBashHitsRequired = 3;

	private static RagdollConfig instance;

	public static RagdollConfig get() {
		if (instance == null) {
			instance = load();
		}
		return instance;
	}

	public static RagdollConfig reload() {
		instance = load();
		return instance;
	}

	public void applyPreset(PhysicsConfig.Preset newPreset) {
		this.preset = newPreset;
		PhysicsConfig p = PhysicsConfig.fromPreset(newPreset);
		this.gravity = p.gravity();
		this.euphoriaDuration = p.euphoriaDuration();
		this.initialMuscleTone = p.initialMuscleTone();
		this.residualJointStiffness = p.residualJointStiffness();
		this.jointAngularDamping = p.jointAngularDamping();
		this.groundFrictionScale = p.groundFrictionScale();
		save();
	}

	public void resetToDefaults() {
		RagdollConfig defaults = new RagdollConfig();
		this.enabled = defaults.enabled;
		this.preset = defaults.preset;
		this.corpseLifetimeSeconds = defaults.corpseLifetimeSeconds;
		this.maxActiveRagdolls = defaults.maxActiveRagdolls;
		this.gravity = defaults.gravity;
		this.euphoriaDuration = defaults.euphoriaDuration;
		this.initialMuscleTone = defaults.initialMuscleTone;
		this.residualJointStiffness = defaults.residualJointStiffness;
		this.jointAngularDamping = defaults.jointAngularDamping;
		this.groundFrictionScale = defaults.groundFrictionScale;
		this.deathImpulseMultiplier = defaults.deathImpulseMultiplier;
		this.activeStaggerEnabled = defaults.activeStaggerEnabled;
		this.activeStaggerChance = defaults.activeStaggerChance;
		this.activeStaggerDuration = defaults.activeStaggerDuration;
		this.spiderDeathCurlEnabled = defaults.spiderDeathCurlEnabled;
		this.skeletonCollapseEnabled = defaults.skeletonCollapseEnabled;
		this.skeletonCollapseChance = defaults.skeletonCollapseChance;
		this.heavyWeaponLaunchEnabled = defaults.heavyWeaponLaunchEnabled;
		this.lavaBurnEnabled = defaults.lavaBurnEnabled;
		this.suppressDeathPoof = defaults.suppressDeathPoof;
		this.disableDeathRedOverlay = defaults.disableDeathRedOverlay;
		this.playerPushCorpses = defaults.playerPushCorpses;
		this.corpseGrabEnabled = defaults.corpseGrabEnabled;
		this.corpseGrabStrength = defaults.corpseGrabStrength;
		this.corpseMeleeInteraction = defaults.corpseMeleeInteraction;
		this.corpseExplosionInteraction = defaults.corpseExplosionInteraction;
		this.impactSounds = defaults.impactSounds;
		this.ragdollPlayers = defaults.ragdollPlayers;
		this.bloodEnabled = defaults.bloodEnabled;
		this.combatBloodEnabled = defaults.combatBloodEnabled;
		this.bloodMistEnabled = defaults.bloodMistEnabled;
		this.bloodPoolEnabled = defaults.bloodPoolEnabled;
		this.bloodIntensity = defaults.bloodIntensity;
		this.bloodPoolMaxRadius = defaults.bloodPoolMaxRadius;
		this.bloodBleedDurationSeconds = defaults.bloodBleedDurationSeconds;
		this.realisticMobBloodColors = defaults.realisticMobBloodColors;
		this.woundDecalsEnabled = defaults.woundDecalsEnabled;
		this.disarmOnDeath = defaults.disarmOnDeath;
		this.disarmChance = defaults.disarmChance;
		this.stuckArrowsEnabled = defaults.stuckArrowsEnabled;
		this.wallPinEnabled = defaults.wallPinEnabled;
		this.wallPinMaxDist = defaults.wallPinMaxDist;
		this.gibEnabled = defaults.gibEnabled;
		this.gibExplosionMaxDist = defaults.gibExplosionMaxDist;
		this.gibBashHitsRequired = defaults.gibBashHitsRequired;
		save();
	}

	public PhysicsConfig toPhysicsConfig() {
		PhysicsConfig base = PhysicsConfig.fromPreset(this.preset);
		return new PhysicsConfig(
			this.gravity,
			base.substepDt(),
			base.maxSubstepsPerFrame(),
			base.solverIterations(),
			this.euphoriaDuration,
			this.initialMuscleTone,
			this.residualJointStiffness,
			this.jointAngularDamping,
			base.linearAirDrag(),
			base.angularAirDrag(),
			base.restitution(),
			base.restitutionVelocityThreshold(),
			this.groundFrictionScale,
			base.sleepLinearThreshold(),
			base.sleepAngularThreshold(),
			base.sleepDelaySeconds()
		);
	}

	public static RagdollConfig load() {
		if (Files.exists(CONFIG_PATH)) {
			try {
				String json = Files.readString(CONFIG_PATH);
				RagdollConfig loaded = GSON.fromJson(json, RagdollConfig.class);
				if (loaded != null) {
					loaded.clamp();
					return loaded;
				}
			} catch (Exception e) {
				KineticRagdollMod.LOGGER.warn("Failed to read kinetic_ragdoll.json, using defaults", e);
			}
		}
		RagdollConfig cfg = new RagdollConfig();
		cfg.save();
		return cfg;
	}

	public void save() {
		clamp();
		try {
			Files.createDirectories(CONFIG_PATH.getParent());
			Files.writeString(CONFIG_PATH, GSON.toJson(this));
		} catch (IOException e) {
			KineticRagdollMod.LOGGER.warn("Failed to save kinetic_ragdoll.json", e);
		}
	}

	private void clamp() {
		if (this.preset == null) {
			this.preset = PhysicsConfig.Preset.GTA4_SOURCE;
		}
		this.corpseLifetimeSeconds = Math.max(2.0f, Math.min(300.0f, this.corpseLifetimeSeconds));
		this.maxActiveRagdolls = Math.max(4, Math.min(128, this.maxActiveRagdolls));
		this.gravity = Math.max(-60.0f, Math.min(-4.0f, this.gravity));
		this.euphoriaDuration = Math.max(0.0f, Math.min(2.5f, this.euphoriaDuration));
		this.initialMuscleTone = Math.max(0.0f, Math.min(1.0f, this.initialMuscleTone));
		this.residualJointStiffness = Math.max(0.0f, Math.min(0.6f, this.residualJointStiffness));
		this.jointAngularDamping = Math.max(0.1f, Math.min(1.5f, this.jointAngularDamping));
		this.groundFrictionScale = Math.max(0.1f, Math.min(2.5f, this.groundFrictionScale));
		this.deathImpulseMultiplier = Math.max(0.2f, Math.min(4.0f, this.deathImpulseMultiplier));
		this.activeStaggerChance = Math.max(0.0f, Math.min(1.0f, this.activeStaggerChance));
		this.activeStaggerDuration = Math.max(0.5f, Math.min(2.5f, this.activeStaggerDuration));
		this.skeletonCollapseChance = Math.max(0.0f, Math.min(1.0f, this.skeletonCollapseChance));
		this.corpseGrabStrength = Math.max(0.5f, Math.min(2.0f, this.corpseGrabStrength));
		this.bloodIntensity = Math.max(0.1f, Math.min(3.0f, this.bloodIntensity));
		this.bloodPoolMaxRadius = Math.max(0.20f, Math.min(1.50f, this.bloodPoolMaxRadius));
		this.bloodBleedDurationSeconds = Math.max(0.8f, Math.min(20.0f, this.bloodBleedDurationSeconds));
		this.disarmChance = Math.max(0.0f, Math.min(1.0f, this.disarmChance));
		this.wallPinMaxDist = Math.max(0.8f, Math.min(5.0f, this.wallPinMaxDist));
		this.gibExplosionMaxDist = Math.max(1.5f, Math.min(10.0f, this.gibExplosionMaxDist));
		this.gibBashHitsRequired = Math.max(1, Math.min(10, this.gibBashHitsRequired));
	}
}
