package com.kineticragdoll.physics;

/**
 * Tunable simulation parameters controlling weight, Euphoria-style neuromuscular
 * tone decay, Source-style anatomical damping, and ground contact behavior.
 */
public record PhysicsConfig(
	float gravity,
	float substepDt,
	int maxSubstepsPerFrame,
	int solverIterations,
	float euphoriaDuration,
	float initialMuscleTone,
	float residualJointStiffness,
	float jointAngularDamping,
	float linearAirDrag,
	float angularAirDrag,
	float restitution,
	float restitutionVelocityThreshold,
	float groundFrictionScale,
	float sleepLinearThreshold,
	float sleepAngularThreshold,
	float sleepDelaySeconds
) {
	public enum Preset {
		GTA4_SOURCE,
		GTA4_EUPHORIA,
		SOURCE_HEAVY,
		CINEMATIC
	}

	public static PhysicsConfig fromPreset(Preset preset) {
		return switch (preset) {
			case GTA4_SOURCE -> new PhysicsConfig(
				-24.0f,
				1.0f / 120.0f,
				6,
				6,
				0.65f,
				0.62f,
				0.13f,
				0.84f,
				0.35f,
				1.45f,
				0.08f,
				1.60f,
				1.00f,
				0.06f,
				0.22f,
				0.45f
			);
			case GTA4_EUPHORIA -> new PhysicsConfig(
				-23.5f,
				1.0f / 120.0f,
				6,
				6,
				0.85f,
				0.74f,
				0.16f,
				0.88f,
				0.32f,
				1.60f,
				0.06f,
				1.80f,
				1.05f,
				0.06f,
				0.24f,
				0.45f
			);
			case SOURCE_HEAVY -> new PhysicsConfig(
				-25.5f,
				1.0f / 120.0f,
				6,
				6,
				0.35f,
				0.42f,
				0.11f,
				0.86f,
				0.38f,
				1.50f,
				0.10f,
				1.50f,
				1.00f,
				0.06f,
				0.22f,
				0.40f
			);
			case CINEMATIC -> new PhysicsConfig(
				-21.5f,
				1.0f / 120.0f,
				6,
				6,
				0.70f,
				0.58f,
				0.12f,
				0.78f,
				0.25f,
				1.15f,
				0.12f,
				1.30f,
				0.92f,
				0.05f,
				0.20f,
				0.50f
			);
		};
	}
}
