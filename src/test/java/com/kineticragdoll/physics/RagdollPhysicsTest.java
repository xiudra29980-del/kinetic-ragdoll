package com.kineticragdoll.physics;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

class RagdollPhysicsTest {
	private static RagdollSimulation buildHumanoid(PhysicsConfig config, float startY) {
		RagdollSimulation sim = new RagdollSimulation(config);

		RigidBodyPart body = new RigidBodyPart(
			0, "body", RigidBodyPart.PartRole.CORE,
			new Vector3f(0.0f, startY + 1.125f, 0.0f), new Quaternionf(),
			new Vector3f(0.25f, 0.375f, 0.125f), new Vector3f(0.0f, 0.375f, 0.0f), 32.0f
		);
		RigidBodyPart head = new RigidBodyPart(
			1, "head", RigidBodyPart.PartRole.HEAD,
			new Vector3f(0.0f, startY + 1.75f, 0.0f), new Quaternionf(),
			new Vector3f(0.25f, 0.25f, 0.25f), new Vector3f(0.0f, -0.25f, 0.0f), 9.0f
		);
		RigidBodyPart rightArm = new RigidBodyPart(
			2, "right_arm", RigidBodyPart.PartRole.ARM,
			new Vector3f(-0.375f, startY + 1.125f, 0.0f), new Quaternionf(),
			new Vector3f(0.125f, 0.375f, 0.125f), new Vector3f(0.0625f, 0.25f, 0.0f), 6.5f
		);
		RigidBodyPart leftArm = new RigidBodyPart(
			3, "left_arm", RigidBodyPart.PartRole.ARM,
			new Vector3f(0.375f, startY + 1.125f, 0.0f), new Quaternionf(),
			new Vector3f(0.125f, 0.375f, 0.125f), new Vector3f(-0.0625f, 0.25f, 0.0f), 6.5f
		);
		RigidBodyPart rightLeg = new RigidBodyPart(
			4, "right_leg", RigidBodyPart.PartRole.LEG,
			new Vector3f(-0.119f, startY + 0.375f, 0.0f), new Quaternionf(),
			new Vector3f(0.125f, 0.375f, 0.125f), new Vector3f(0.0f, 0.375f, 0.0f), 10.5f
		);
		RigidBodyPart leftLeg = new RigidBodyPart(
			5, "left_leg", RigidBodyPart.PartRole.LEG,
			new Vector3f(0.119f, startY + 0.375f, 0.0f), new Quaternionf(),
			new Vector3f(0.125f, 0.375f, 0.125f), new Vector3f(0.0f, 0.375f, 0.0f), 10.5f
		);

		sim.addPart(body, true);
		sim.addPart(head, false);
		sim.addPart(rightArm, false);
		sim.addPart(leftArm, false);
		sim.addPart(rightLeg, false);
		sim.addPart(leftLeg, false);

		// Neck
		sim.addJoint(new RagdollJoint(
			body, head,
			new Vector3f(0.0f, startY + 1.50f, 0.0f),
			new Vector3f(0.0f, 1.0f, 0.0f),
			-0.65f, 0.75f, -0.55f, 0.55f, -0.75f, 0.75f, 0.90f, 0.90f
		));
		// Shoulders
		sim.addJoint(new RagdollJoint(
			body, rightArm,
			new Vector3f(-0.3125f, startY + 1.375f, 0.0f),
			new Vector3f(0.0f, -1.0f, 0.0f),
			-1.85f, 0.85f, -1.75f, 0.45f, -0.80f, 0.80f, 0.55f, 0.85f
		));
		sim.addJoint(new RagdollJoint(
			body, leftArm,
			new Vector3f(0.3125f, startY + 1.375f, 0.0f),
			new Vector3f(0.0f, -1.0f, 0.0f),
			-1.85f, 0.85f, -0.45f, 1.75f, -0.80f, 0.80f, 0.55f, 0.85f
		));
		// Hips
		sim.addJoint(new RagdollJoint(
			body, rightLeg,
			new Vector3f(-0.119f, startY + 0.75f, 0.0f),
			new Vector3f(0.0f, -1.0f, 0.0f),
			-1.45f, 0.45f, -0.65f, 0.25f, -0.38f, 0.38f, 0.70f, 0.95f
		));
		sim.addJoint(new RagdollJoint(
			body, leftLeg,
			new Vector3f(0.119f, startY + 0.75f, 0.0f),
			new Vector3f(0.0f, -1.0f, 0.0f),
			-1.45f, 0.45f, -0.25f, 0.65f, -0.38f, 0.38f, 0.70f, 0.95f
		));
		return sim;
	}

	private static WorldCollider flatFloor(float friction) {
		return (minX, minY, minZ, maxX, maxY, maxZ, out) -> {
			if (minY < 0.0 && maxY > -1.0) {
				out.add(new WorldCollider.ColliderBox(-100.0, -1.0, -100.0, 100.0, 0.0, 100.0, friction));
			}
		};
	}

	@Test
	void heavyCollapseSettlesCleanlyWithoutStretchOrNaN() {
		RagdollSimulation sim = buildHumanoid(PhysicsConfig.fromPreset(PhysicsConfig.Preset.GTA4_SOURCE), 0.0f);
		sim.configureEuphoriaReflex(new Vector3f(0.0f, 0.0f, 1.0f), 0.85f, false, 42L);
		sim.applyImpulseAtPoint(new Vector3f(0.0f, 1.75f, -0.1f), new Vector3f(25.0f, 15.0f, 180.0f), 0.55f);

		assertTrue(sim.getCurrentMuscleTone() > 0.5f, "Initial Euphoria muscle tone should be active");

		WorldCollider floor = flatFloor(0.6f);
		for (int i = 0; i < 240; i++) { // 4 seconds at 60 FPS
			sim.step(1.0f / 60.0f, floor);
		}

		assertTrue(sim.getCurrentMuscleTone() < 0.02f, "Euphoria muscle tone should decay after collapse");
		assertTrue(sim.isSleeping(), "Corpse should settle and sleep cleanly on flat floor");

		for (RigidBodyPart part : sim.getParts()) {
			assertTrue(Float.isFinite(part.pos.x) && Float.isFinite(part.pos.y) && Float.isFinite(part.pos.z));
			assertTrue(Float.isFinite(part.rot.w));
			assertTrue(part.pos.y > -0.15f && part.pos.y < 1.0f,
				"Part " + part.name + " should rest on floor, was y=" + part.pos.y);
		}

		for (RagdollJoint joint : sim.getJoints()) {
			Vector3f pA = joint.parent.rot.transform(joint.anchorLocalParent, new Vector3f()).add(joint.parent.pos);
			Vector3f pB = joint.child.rot.transform(joint.anchorLocalChild, new Vector3f()).add(joint.child.pos);
			float anchorError = pA.distance(pB);
			assertTrue(anchorError < 0.04f, "Joint " + joint.child.name + " stretched by " + anchorError);
		}
	}

	@Test
	void explosionImpulseThrowsRagdollAndMaintainsJointIntegrity() {
		RagdollSimulation sim = buildHumanoid(PhysicsConfig.fromPreset(PhysicsConfig.Preset.SOURCE_HEAVY), 0.0f);
		sim.configureEuphoriaReflex(new Vector3f(1.0f, 0.5f, 0.0f), 0.5f, true, 99L);
		sim.applyRadialExplosion(new Vector3f(-1.5f, 0.3f, 0.0f), 6.0f, 18.0f, 99L);

		WorldCollider floor = flatFloor(0.6f);
		for (int i = 0; i < 300; i++) {
			sim.step(1.0f / 60.0f, floor);
		}

		assertTrue(sim.getRootPart().pos.x > 0.8f, "Blast should launch ragdoll away from explosion center");
		for (RagdollJoint joint : sim.getJoints()) {
			Vector3f pA = joint.parent.rot.transform(joint.anchorLocalParent, new Vector3f()).add(joint.parent.pos);
			Vector3f pB = joint.child.rot.transform(joint.anchorLocalChild, new Vector3f()).add(joint.child.pos);
			assertTrue(pA.distance(pB) < 0.05f, "Joint must remain intact even after explosion");
		}
	}

	@Test
	void iceSurfaceProducesMoreSlidingThanStone() {
		RagdollSimulation stoneSim = buildHumanoid(PhysicsConfig.fromPreset(PhysicsConfig.Preset.GTA4_SOURCE), 0.0f);
		RagdollSimulation iceSim = buildHumanoid(PhysicsConfig.fromPreset(PhysicsConfig.Preset.GTA4_SOURCE), 0.0f);

		Vector3f push = new Vector3f(180.0f, 10.0f, 0.0f);
		stoneSim.applyImpulseAtPoint(new Vector3f(0.0f, 1.1f, 0.0f), push, 0.9f);
		iceSim.applyImpulseAtPoint(new Vector3f(0.0f, 1.1f, 0.0f), push, 0.9f);

		WorldCollider stone = flatFloor(0.6f);
		WorldCollider ice = flatFloor(0.98f);
		for (int i = 0; i < 180; i++) {
			stoneSim.step(1.0f / 60.0f, stone);
			iceSim.step(1.0f / 60.0f, ice);
		}

		assertTrue(iceSim.getRootPart().pos.x > stoneSim.getRootPart().pos.x + 0.5f,
			"Ice slide distance (" + iceSim.getRootPart().pos.x + ") should exceed stone (" + stoneSim.getRootPart().pos.x + ")");
	}

	@Test
	void removingFloorWakesSleepingCorpse() {
		RagdollSimulation sim = buildHumanoid(PhysicsConfig.fromPreset(PhysicsConfig.Preset.GTA4_SOURCE), 0.0f);
		sim.applyImpulseAtPoint(new Vector3f(0.0f, 1.5f, 0.0f), new Vector3f(0.0f, 0.0f, 40.0f), 0.6f);

		WorldCollider floor = flatFloor(0.6f);
		for (int i = 0; i < 240; i++) {
			sim.step(1.0f / 60.0f, floor);
		}
		assertTrue(sim.isSleeping());
		float restingY = sim.getRootPart().pos.y;

		WorldCollider emptyAir = (minX, minY, minZ, maxX, maxY, maxZ, out) -> {};
		for (int i = 0; i < 30; i++) {
			sim.step(1.0f / 60.0f, emptyAir);
		}
		assertFalse(sim.isSleeping());
		assertTrue(sim.getRootPart().pos.y < restingY - 1.0f, "Corpse should fall when floor disappears");
	}

	@Test
	void renderCoordinateRoundTripPreservesExactWorldPose() {
		float scale = 0.9375f; // e.g. Villager renderer scale
		float bodyRotDeg = 47.0f;
		Vector3f entityOrigin = new Vector3f(12.5f, 64.0f, -8.25f);

		org.joml.Matrix4f renderBase = new org.joml.Matrix4f()
			.scale(scale, scale, scale)
			.scale(-1.0f, -1.0f, 1.0f)
			.translate(0.0f, -1.501f, 0.0f);
		org.joml.Matrix4f renderBaseInv = new org.joml.Matrix4f(renderBase).invert();

		org.joml.Matrix4f spawnMat = new org.joml.Matrix4f()
			.scale(scale, scale, scale)
			.rotateY((float) Math.toRadians(180.0f - bodyRotDeg))
			.scale(-1.0f, -1.0f, 1.0f)
			.translate(0.0f, -1.501f, 0.0f);

		// Simulated arm part in model space: offset (-5, 2, 0) px with rotation
		org.joml.Matrix4f partModelMat = new org.joml.Matrix4f()
			.translate(-5.0f / 16.0f, 2.0f / 16.0f, 0.0f)
			.rotateZYX(0.15f, -0.35f, -0.60f);

		org.joml.Matrix4f worldMat = new org.joml.Matrix4f(spawnMat).mul(partModelMat);
		Vector3f pivotWorld = worldMat.getTranslation(new Vector3f()).add(entityOrigin);
		org.joml.Matrix3f rot3 = new org.joml.Matrix3f();
		worldMat.get3x3(rot3);
		rot3.m00 /= scale; rot3.m01 /= scale; rot3.m02 /= scale;
		rot3.m10 /= scale; rot3.m11 /= scale; rot3.m12 /= scale;
		rot3.m20 /= scale; rot3.m21 /= scale; rot3.m22 /= scale;
		Quaternionf rotWorld = rot3.getNormalizedRotation(new Quaternionf()).normalize();

		// Recover model-space pivot & rotation using renderBaseInv + RotZ(180)
		Vector3f rel = new Vector3f(pivotWorld).sub(entityOrigin);
		Vector3f recoveredPx = renderBaseInv.transformPosition(rel, new Vector3f()).mul(16.0f);
		Quaternionf recoveredRot = new Quaternionf(0.0f, 0.0f, 1.0f, 0.0f).mul(rotWorld).normalize();
		Vector3f euler = RotationUtils.toEulerZYX(recoveredRot, new Vector3f());

		org.joml.Matrix4f renderedWorld = new org.joml.Matrix4f(renderBase)
			.translate(recoveredPx.x / 16.0f, recoveredPx.y / 16.0f, recoveredPx.z / 16.0f)
			.rotateZYX(euler.z, euler.y, euler.x);

		// Verify a sample vertex on the arm lands at the exact same world coordinates
		Vector3f expectedPoint = worldMat.transformPosition(new Vector3f(-0.1f, 0.6f, 0.05f), new Vector3f()).add(entityOrigin);
		Vector3f actualPoint = renderedWorld.transformPosition(new Vector3f(-0.1f, 0.6f, 0.05f), new Vector3f()).add(entityOrigin);
		assertEquals(0.0f, expectedPoint.distance(actualPoint), 1e-4f);
	}

	@Test
	void bloodPoolClipsToCliffEdgesAndStairRisers() {
		// Single ledge block [0..1] x [0..1], void at x > 1, plus upper stair step [0..0.5] x [1..1.5] x [0..1]
		List<WorldCollider.ColliderBox> boxes = List.of(
			new WorldCollider.ColliderBox(0.0, 0.0, 0.0, 1.0, 1.0, 1.0, 0.6f),
			new WorldCollider.ColliderBox(0.0, 1.0, 0.0, 0.5, 1.5, 1.0, 0.6f)
		);

		List<BloodPoolClipper.ClippedPatch> patches = new java.util.ArrayList<>();
		// Pool centered at x=0.8, y=1.0, z=0.5 with radius 0.6 (overhangs cliff x>1 and overlaps stair riser x<0.5)
		BloodPoolClipper.clipPoolToColliders(0.8, 1.0, 0.5, 0.6f, boxes, patches);

		assertFalse(patches.isEmpty());
		for (BloodPoolClipper.ClippedPatch p : patches) {
			assertTrue(p.minX() >= 0.5f - 1e-4f, "Patch must not extend under upper stair step: " + p);
			assertTrue(p.maxX() <= 1.0f + 1e-4f, "Patch must not overhang cliff edge into air: " + p);
			assertTrue(p.u0() >= 0.0f && p.u1() <= 1.0f && p.v0() >= 0.0f && p.v1() <= 1.0f);
		}
	}

	@Test
	void spiderTightLegClusterSettlesCleanlyWithoutSelfCollisionJitter() {
		PhysicsConfig cfg = PhysicsConfig.fromPreset(PhysicsConfig.Preset.GTA4_SOURCE);
		RagdollSimulation sim = new RagdollSimulation(cfg);

		// Mirror SpiderModel: body0 (head-thorax), body1 (abdomen), head, and 8 closely packed legs 1px (0.0625m) apart
		RigidBodyPart body0 = new RigidBodyPart(
			0, "body0", RigidBodyPart.PartRole.CORE,
			new Vector3f(0.0f, 0.50f, 0.0f), new Quaternionf(),
			new Vector3f(0.1875f, 0.1875f, 0.1875f), new Vector3f(0.0f, 0.0f, 0.0f), 16.0f
		);
		RigidBodyPart body1 = new RigidBodyPart(
			1, "body1", RigidBodyPart.PartRole.APPENDAGE,
			new Vector3f(0.0f, 0.50f, 0.55f), new Quaternionf(),
			new Vector3f(0.3125f, 0.25f, 0.375f), new Vector3f(0.0f, 0.0f, -0.375f), 10.0f
		);
		sim.addPart(body0, true);
		sim.addPart(body1, false);
		sim.addJoint(new RagdollJoint(
			body0, body1, new Vector3f(0.0f, 0.50f, 0.175f), new Vector3f(0.0f, 0.0f, 1.0f),
			-0.38f, 0.45f, -0.38f, 0.38f, -0.25f, 0.25f, 1.35f, 1.12f
		));

		int nextIdx = 2;
		float[] legZs = {-0.125f, -0.0625f, 0.0f, 0.0625f};
		for (int side = -1; side <= 1; side += 2) {
			for (int k = 0; k < legZs.length; k++) {
				String name = (side < 0 ? "right_" : "left_") + "leg" + k;
				float anchorX = side * 0.25f;
				float legX = anchorX + side * 0.45f;
				float legZ = legZs[k];
				RigidBodyPart leg = new RigidBodyPart(
					nextIdx++, name, RigidBodyPart.PartRole.LEG,
					new Vector3f(legX, 0.45f, legZ), new Quaternionf(),
					new Vector3f(0.50f, 0.0625f, 0.0625f), new Vector3f(-side * 0.45f, 0.0f, 0.0f), 3.0f
				);
				sim.addPart(leg, false);
				sim.addJoint(new RagdollJoint(
					body0, leg, new Vector3f(anchorX, 0.45f, legZ), new Vector3f(side, -0.2f, 0.0f).normalize(),
					-0.72f, 0.72f, -0.65f, 0.65f, -0.28f, 0.28f, 0.78f, 1.15f
				));
			}
		}

		List<RigidBodyPart> parts = sim.getParts();
		for (int i = 0; i < parts.size(); i++) {
			for (int j = i + 1; j < parts.size(); j++) {
				if (parts.get(i).role == RigidBodyPart.PartRole.LEG && parts.get(j).role == RigidBodyPart.PartRole.LEG) {
					sim.ignoreSelfCollision(parts.get(i).index, parts.get(j).index);
				}
			}
		}
		sim.finalizeRestPose();
		sim.setInitialVelocity(new Vector3f(2.0f, 0.6f, 0.5f));

		WorldCollider flatFloor = (minX, minY, minZ, maxX, maxY, maxZ, out) ->
			out.add(new WorldCollider.ColliderBox(-20.0, -1.0, -20.0, 20.0, 0.0, 20.0, 0.6f));

		// Simulate 2.2 seconds and assert angular speeds damp down smoothly instead of jittering continuously
		for (int f = 0; f < 132; f++) {
			sim.step(1.0f / 60.0f, flatFloor);
		}
		float maxPostSettleAngSpeed = 0.0f;
		for (int i = 0; i < parts.size(); i++) {
			maxPostSettleAngSpeed = Math.max(maxPostSettleAngSpeed, parts.get(i).angVel.length());
		}
		assertTrue(maxPostSettleAngSpeed < 0.75f, "Spider rig must settle smoothly without leg jitter, got angVel=" + maxPostSettleAngSpeed);
	}

	@Test
	void liveArrowBonePoseTransfersExactlyIntoRigidBodyLocalFrame() {
		// Simulate a rotated zombie head while alive (head rotated +0.42 rad yaw, -0.25 rad pitch, body yaw 75 deg)
		Vector3f entityOrigin = new Vector3f(-4.5f, 64.0f, 18.25f);
		float bodyRotDeg = 75.0f;
		org.joml.Matrix4f headPartToEntity = new org.joml.Matrix4f()
			.rotateY((float) Math.toRadians(180.0f - bodyRotDeg))
			.scale(-1.0f, -1.0f, 1.0f)
			.translate(0.0f, -1.501f, 0.0f)
			.translate(0.0f, 0.0f, 0.0f)
			.rotateZYX(0.0f, 0.42f, -0.25f);

		// Cube bounds of head: [-0.25..0.25] x [-0.50..0.00] y x [-0.25..0.25] z in head unscaled block space
		Vector3f comLocal = new Vector3f(0.0f, -0.25f, 0.0f);
		Vector3f halfExtents = new Vector3f(0.25f, 0.25f, 0.25f);

		Vector3f boundLocalBlocks = new Vector3f(0.08f, -0.20f, -0.21f);
		Vector3f boundLocalDir = new Vector3f(0.05f, -0.10f, 1.0f).normalize();

		// Extract RigidBodyPart at moment of death from headPartToEntity
		Vector3f pivotWorld = headPartToEntity.transformPosition(new Vector3f(0.0f, 0.0f, 0.0f), new Vector3f()).add(entityOrigin);
		org.joml.Matrix3f rotMat = new org.joml.Matrix3f();
		headPartToEntity.get3x3(rotMat);
		Quaternionf rotWorld = rotMat.getNormalizedRotation(new Quaternionf()).normalize();
		Vector3f comWorld = rotWorld.transform(comLocal, new Vector3f()).add(pivotWorld);
		RigidBodyPart corpseHead = new RigidBodyPart(
			1, "head", RigidBodyPart.PartRole.HEAD,
			comWorld, rotWorld, halfExtents, new Vector3f(comLocal).negate(), 9.0f
		);

		// Transfer arrow world pos/dir at death into RigidBodyPart local frame (matching LiveArrowTracker.transferToCorpse)
		Vector3f deathWorldPos = headPartToEntity.transformPosition(boundLocalBlocks, new Vector3f()).add(entityOrigin);
		Vector3f deathWorldDir = headPartToEntity.transformDirection(boundLocalDir, new Vector3f()).normalize();
		Vector3f corpseLocalOffset = corpseHead.rot.transformInverse(new Vector3f(deathWorldPos).sub(corpseHead.pos), new Vector3f());
		Vector3f corpseLocalDir = corpseHead.rot.transformInverse(deathWorldDir, new Vector3f()).normalize();

		// Apply a 3D ragdoll tumble rotation and verify reconstructed world arrow matches RigidBodyPart tumble
		corpseHead.rot.rotateXYZ(0.95f, -0.60f, 1.25f).normalize();
		corpseHead.pos.add(1.4f, -0.8f, 0.7f);

		Vector3f tumbledFromBoneLocal = corpseHead.rot.transform(new Vector3f(boundLocalBlocks).sub(comLocal), new Vector3f()).add(corpseHead.pos);
		Vector3f tumbledFromTransfer = corpseHead.rot.transform(corpseLocalOffset, new Vector3f()).add(corpseHead.pos);
		assertEquals(0.0f, tumbledFromBoneLocal.distance(tumbledFromTransfer), 1e-4f);

		Vector3f dirFromTransfer = corpseHead.rot.transform(corpseLocalDir, new Vector3f()).normalize();
		assertTrue(dirFromTransfer.dot(corpseHead.rot.transform(boundLocalDir, new Vector3f()).normalize()) > 0.9999f);
	}

	@Test
	void coreAndLimbImpactsReportSeparateSoundChannels() {
		RagdollSimulation sim = buildHumanoid(PhysicsConfig.fromPreset(PhysicsConfig.Preset.GTA4_SOURCE), 0.25f);
		sim.applyImpulseAtPoint(new Vector3f(0.0f, 1.85f, 0.0f), new Vector3f(24.0f, -10.0f, 135.0f), 0.55f);

		WorldCollider floor = flatFloor(0.65f);
		float maxCoreSpeed = 0.0f;
		float maxLimbSpeed = 0.0f;
		Vector3f recordedLimbPos = new Vector3f();
		Vector3f scratchPos = new Vector3f();

		for (int i = 0; i < 120; i++) {
			sim.step(1.0f / 60.0f, floor);
			float core = sim.consumeCoreImpactSpeed();
			float limb = sim.consumeLimbImpact(scratchPos);
			assertEquals(0.0f, sim.consumeCoreImpactSpeed(), 1e-6f);
			assertEquals(0.0f, sim.consumeLimbImpact(new Vector3f()), 1e-6f);

			if (core > maxCoreSpeed) {
				maxCoreSpeed = core;
			}
			if (limb > maxLimbSpeed) {
				maxLimbSpeed = limb;
				recordedLimbPos.set(scratchPos);
			}
		}

		assertTrue(maxCoreSpeed > 1.0f, "Expected strong torso core impact speed, got " + maxCoreSpeed);
		assertTrue(maxLimbSpeed > 1.0f, "Expected secondary limb impact speed, got " + maxLimbSpeed);
		assertTrue(Float.isFinite(recordedLimbPos.x) && Float.isFinite(recordedLimbPos.y) && Float.isFinite(recordedLimbPos.z));
		assertTrue(recordedLimbPos.y >= -0.35f && recordedLimbPos.y < 1.5f,
			"Limb impact should happen near ground plane, got y=" + recordedLimbPos.y);
	}

	@Test
	void waterBuoyancyFloatsNormalCorpsesAndSinksHeavyIronGolem() {
		WorldCollider river = new WorldCollider() {
			@Override
			public void collectBlockColliders(double minX, double minY, double minZ, double maxX, double maxY, double maxZ, List<ColliderBox> out) {
				if (minY < -2.0 && maxY > -3.0) {
					out.add(new ColliderBox(-100.0, -3.0, -100.0, 100.0, -2.0, 100.0, 0.6f));
				}
			}

			@Override
			public FluidSample sampleFluid(double x, double y, double z, float halfHeight) {
				float span = Math.max(0.14f, halfHeight);
				double bottomY = y - span;
				if (bottomY >= 0.0 || y < -2.0) {
					return FluidSample.DRY;
				}
				float sub = (float) Math.max(0.0, Math.min(1.0, (0.0 - bottomY) / (2.0 * span)));
				return new FluidSample(sub, 0.35f, 0.0f, 0.0f, false);
			}
		};

		RagdollSimulation floating = buildHumanoid(PhysicsConfig.fromPreset(PhysicsConfig.Preset.GTA4_SOURCE), 1.5f);
		floating.setWaterBuoyancyScale(1.85f);
		floating.applyImpulseAtPoint(new Vector3f(0.0f, 2.2f, 0.0f), new Vector3f(10.0f, -45.0f, 30.0f), 0.5f);

		float maxSplash = 0.0f;
		Vector3f splashPos = new Vector3f();
		for (int i = 0; i < 180; i++) {
			floating.step(1.0f / 60.0f, river);
			float s = floating.consumeWaterSplash(splashPos);
			if (s > maxSplash) {
				maxSplash = s;
			}
		}

		RigidBodyPart torso = floating.getRootPart();
		assertTrue(maxSplash > 1.5f, "Dropping into water should record a strong entry splash, got " + maxSplash);
		assertTrue(floating.isInWater(), "Floating corpse should stay in water");
		assertFalse(floating.isSleeping(), "Floating buoyant corpse should gently bob/drift rather than freeze asleep");
		assertTrue(torso.pos.y > -0.45f && torso.pos.y < 0.45f,
			"Normal corpse torso should float near water surface y=0, got y=" + torso.pos.y);
		assertTrue(torso.pos.x > 0.3f, "River flow should carry floating corpse downstream, got x=" + torso.pos.x);

		RagdollSimulation heavyGolem = buildHumanoid(PhysicsConfig.fromPreset(PhysicsConfig.Preset.GTA4_SOURCE), 0.5f);
		heavyGolem.setWaterBuoyancyScale(0.62f);
		for (int i = 0; i < 180; i++) {
			heavyGolem.step(1.0f / 60.0f, river);
		}
		assertTrue(heavyGolem.getRootPart().pos.y < -1.0f,
			"Dense metallic entity should sink toward riverbed (-2.0), got y=" + heavyGolem.getRootPart().pos.y);
	}

	@Test
	void rotationUtilsRoundTripCoversRandomOrientationsAndGimbalLock() {
		java.util.Random rng = new java.util.Random(42L);
		Vector3f euler = new Vector3f();
		Vector3f sample = new Vector3f(0.35f, -0.7f, 0.25f);

		for (int i = 0; i < 100; i++) {
			float ax = (rng.nextFloat() - 0.5f) * 6.0f;
			float ay = (rng.nextFloat() - 0.5f) * 6.0f;
			float az = (rng.nextFloat() - 0.5f) * 6.0f;
			Quaternionf orig = new Quaternionf().rotationZYX(az, ay, ax).normalize();
			RotationUtils.toEulerZYX(orig, euler);
			Quaternionf rebuilt = new Quaternionf().rotationZYX(euler.z, euler.y, euler.x).normalize();

			Vector3f p1 = orig.transform(sample, new Vector3f());
			Vector3f p2 = rebuilt.transform(sample, new Vector3f());
			assertEquals(0.0f, p1.distance(p2), 1e-4f, "Euler round-trip mismatch at sample " + i);
		}

		for (float pitch : new float[]{(float) (Math.PI * 0.5), (float) (-Math.PI * 0.5)}) {
			for (float roll : new float[]{-1.2f, 0.0f, 0.85f}) {
				Quaternionf gimbal = new Quaternionf().rotationZYX(0.4f, pitch, roll).normalize();
				RotationUtils.toEulerZYX(gimbal, euler);
				Quaternionf rebuilt = new Quaternionf().rotationZYX(euler.z, euler.y, euler.x).normalize();
				Vector3f p1 = gimbal.transform(sample, new Vector3f());
				Vector3f p2 = rebuilt.transform(sample, new Vector3f());
				assertEquals(0.0f, p1.distance(p2), 1e-3f, "Gimbal lock mismatch at pitch=" + pitch);
			}
		}
	}

	@Test
	void bipedHipConstraintsPreventLegSplitsUnderFloorAndBlastImpacts() {
		// Mirror Minecraft's EntityModel -> World transform (scale(-1,-1,1)) from ModelRigExtractor
		Quaternionf mcRot = new Quaternionf().rotationZ((float) Math.PI);
		PhysicsConfig cfg = PhysicsConfig.fromPreset(PhysicsConfig.Preset.GTA4_SOURCE);
		RagdollSimulation sim = new RagdollSimulation(cfg);

		float startY = 0.25f;
		RigidBodyPart body = new RigidBodyPart(
			0, "body", RigidBodyPart.PartRole.CORE,
			new Vector3f(0.0f, startY + 1.125f, 0.0f), new Quaternionf(mcRot),
			new Vector3f(0.25f, 0.375f, 0.125f), new Vector3f(0.0f, -0.375f, 0.0f), 32.0f
		);
		// Model +X is left_leg -> rotated by mcRot(Z 180 deg) places left_leg at world -0.119
		RigidBodyPart leftLeg = new RigidBodyPart(
			1, "left_leg", RigidBodyPart.PartRole.LEG,
			new Vector3f(-0.119f, startY + 0.375f, 0.0f), new Quaternionf(mcRot),
			new Vector3f(0.125f, 0.375f, 0.125f), new Vector3f(0.0f, -0.375f, 0.0f), 10.5f
		);
		RigidBodyPart rightLeg = new RigidBodyPart(
			2, "right_leg", RigidBodyPart.PartRole.LEG,
			new Vector3f(0.119f, startY + 0.375f, 0.0f), new Quaternionf(mcRot),
			new Vector3f(0.125f, 0.375f, 0.125f), new Vector3f(0.0f, -0.375f, 0.0f), 10.5f
		);

		sim.addPart(body, true);
		sim.addPart(leftLeg, false);
		sim.addPart(rightLeg, false);
		sim.addJoint(new RagdollJoint(
			body, leftLeg, new Vector3f(-0.119f, startY + 0.75f, 0.0f), new Vector3f(0.0f, -1.0f, 0.0f),
			mcRot, mcRot, new Vector3f(0.0f, -1.0f, 0.0f),
			-1.12f, 0.22f, -0.17f, 0.04f, -0.14f, 0.14f, 0.86f, 1.06f
		));
		sim.addJoint(new RagdollJoint(
			body, rightLeg, new Vector3f(0.119f, startY + 0.75f, 0.0f), new Vector3f(0.0f, -1.0f, 0.0f),
			mcRot, mcRot, new Vector3f(0.0f, -1.0f, 0.0f),
			-1.12f, 0.22f, -0.04f, 0.17f, -0.14f, 0.14f, 0.86f, 1.06f
		));
		sim.addLimbSpreadConstraint(new RagdollSimulation.LimbSpreadConstraint(
			leftLeg, rightLeg, body, mcRot, mcRot, mcRot, new Vector3f(0.0f, -1.0f, 0.0f), 0.64f
		));
		sim.finalizeRestPose();
		sim.configureEuphoriaReflex(new Vector3f(0.0f, 0.0f, 1.0f), 0.55f, true, 77L);

		// Drive torso down + apply aggressive lateral & scissor split forces on both legs
		body.vel.set(0.0f, -5.5f, 2.5f);
		leftLeg.angVel.set(-10.0f, 0.0f, -14.0f);
		rightLeg.angVel.set(10.0f, 0.0f, 14.0f);

		WorldCollider floor = flatFloor(0.6f);
		float maxObservedSpreadRad = 0.0f;
		Vector3f dirLeft = new Vector3f();
		Vector3f dirRight = new Vector3f();
		for (int i = 0; i < 180; i++) {
			sim.step(1.0f / 60.0f, floor);
			leftLeg.rot.transform(new Vector3f(0.0f, 1.0f, 0.0f), dirLeft).normalize();
			rightLeg.rot.transform(new Vector3f(0.0f, 1.0f, 0.0f), dirRight).normalize();
			float dot = Math.max(-1.0f, Math.min(1.0f, dirLeft.dot(dirRight)));
			float spread = (float) Math.acos(dot);
			if (spread > maxObservedSpreadRad) {
				maxObservedSpreadRad = spread;
			}
		}

		assertTrue(maxObservedSpreadRad < 0.72f,
			"Zombie legs must never scissor or split apart; max spread rad=" + maxObservedSpreadRad);
		float restingSpread = (float) Math.acos(Math.max(-1.0f, Math.min(1.0f, dirLeft.dot(dirRight))));
		assertTrue(restingSpread < 0.68f,
			"Resting leg spread must remain natural without splits, got rad=" + restingSpread);
	}

	@Test
	void walkingStrideDeathPoseRelaxesOutOfSplitWithoutFreezing() {
		Quaternionf mcRot = new Quaternionf().rotationZ((float) Math.PI);
		Quaternionf strideLeft = new Quaternionf(mcRot).mul(new Quaternionf().rotationX(-1.05f)).normalize();
		Quaternionf strideRight = new Quaternionf(mcRot).mul(new Quaternionf().rotationX(1.05f)).normalize();

		PhysicsConfig cfg = PhysicsConfig.fromPreset(PhysicsConfig.Preset.GTA4_SOURCE);
		RagdollSimulation sim = new RagdollSimulation(cfg);
		float startY = 0.35f;
		RigidBodyPart body = new RigidBodyPart(
			0, "body", RigidBodyPart.PartRole.CORE,
			new Vector3f(0.0f, startY + 1.125f, 0.0f), new Quaternionf(mcRot),
			new Vector3f(0.25f, 0.375f, 0.125f), new Vector3f(0.0f, -0.375f, 0.0f), 32.0f
		);
		Vector3f hipLeft = new Vector3f(-0.119f, startY + 0.75f, 0.0f);
		Vector3f hipRight = new Vector3f(0.119f, startY + 0.75f, 0.0f);
		RigidBodyPart leftLeg = new RigidBodyPart(
			1, "left_leg", RigidBodyPart.PartRole.LEG,
			strideLeft.transform(new Vector3f(0.0f, 0.375f, 0.0f)).add(hipLeft), new Quaternionf(strideLeft),
			new Vector3f(0.125f, 0.375f, 0.125f), new Vector3f(0.0f, -0.375f, 0.0f), 10.5f
		);
		RigidBodyPart rightLeg = new RigidBodyPart(
			2, "right_leg", RigidBodyPart.PartRole.LEG,
			strideRight.transform(new Vector3f(0.0f, 0.375f, 0.0f)).add(hipRight), new Quaternionf(strideRight),
			new Vector3f(0.125f, 0.375f, 0.125f), new Vector3f(0.0f, -0.375f, 0.0f), 10.5f
		);

		sim.addPart(body, true);
		sim.addPart(leftLeg, false);
		sim.addPart(rightLeg, false);
		sim.addJoint(new RagdollJoint(
			body, leftLeg, hipLeft, strideLeft.transform(new Vector3f(0.0f, 1.0f, 0.0f)),
			mcRot, mcRot, new Vector3f(0.0f, -1.0f, 0.0f),
			-1.12f, 0.22f, -0.17f, 0.04f, -0.14f, 0.14f, 0.86f, 1.06f
		));
		sim.addJoint(new RagdollJoint(
			body, rightLeg, hipRight, strideRight.transform(new Vector3f(0.0f, 1.0f, 0.0f)),
			mcRot, mcRot, new Vector3f(0.0f, -1.0f, 0.0f),
			-1.12f, 0.22f, -0.04f, 0.17f, -0.14f, 0.14f, 0.86f, 1.06f
		));
		sim.addLimbSpreadConstraint(new RagdollSimulation.LimbSpreadConstraint(
			leftLeg, rightLeg, body, mcRot, mcRot, mcRot, new Vector3f(0.0f, -1.0f, 0.0f), 0.64f
		));
		sim.finalizeRestPose();

		WorldCollider floor = flatFloor(0.6f);
		for (int i = 0; i < 150; i++) {
			sim.step(1.0f / 60.0f, floor);
		}
		Vector3f dirLeft = leftLeg.rot.transform(new Vector3f(0.0f, 1.0f, 0.0f), new Vector3f()).normalize();
		Vector3f dirRight = rightLeg.rot.transform(new Vector3f(0.0f, 1.0f, 0.0f), new Vector3f()).normalize();
		float restingSpread = (float) Math.acos(Math.max(-1.0f, Math.min(1.0f, dirLeft.dot(dirRight))));
		assertTrue(restingSpread < 0.70f,
			"Mid-stride death legs must relax cleanly out of split instead of locking at 120 deg; got rad=" + restingSpread);
	}

	@Test
	void ironGolemArmsStayPinnedToShouldersUnderBlastAndMidAttackDeath() {
		Quaternionf mcRot = new Quaternionf().rotationZ((float) Math.PI);
		// Simulate Iron Golem dying with arms raised mid-slam (-1.6 rad around X)
		Quaternionf raisedArmRot = new Quaternionf(mcRot).mul(new Quaternionf().rotationX(-1.6f)).normalize();
		PhysicsConfig cfg = PhysicsConfig.fromPreset(PhysicsConfig.Preset.GTA4_SOURCE);
		RagdollSimulation sim = new RagdollSimulation(cfg);

		// Iron Golem torso COM ~1.53m, shoulder line at y=1.94m, arm cubes offset at model X=+-11/16 (world -+0.6875)
		float shoulderY = 1.94f;
		RigidBodyPart body = new RigidBodyPart(
			0, "body", RigidBodyPart.PartRole.CORE,
			new Vector3f(0.0f, 1.53f, 0.0f), new Quaternionf(mcRot),
			new Vector3f(0.5625f, 0.53125f, 0.34375f), new Vector3f(0.0f, -0.40625f, 0.03125f), 145.0f
		);
		Vector3f rightShoulderAnchorLocalInArm = new Vector3f(-0.6325f, 0.0f, 0.0f);
		Vector3f armComLocal = new Vector3f(-0.6875f, 0.78125f, 0.0f);
		Vector3f rightComOffsetFromShoulder = new Vector3f(armComLocal).sub(rightShoulderAnchorLocalInArm);
		Vector3f rightShoulderWorld = new Vector3f(0.6325f, shoulderY, 0.0f);
		RigidBodyPart rightArm = new RigidBodyPart(
			1, "right_arm", RigidBodyPart.PartRole.ARM,
			raisedArmRot.transform(rightComOffsetFromShoulder, new Vector3f()).add(rightShoulderWorld),
			new Quaternionf(raisedArmRot),
			new Vector3f(0.125f, 0.9375f, 0.1875f), new Vector3f(armComLocal).negate(), 65.0f
		);

		Vector3f leftShoulderAnchorLocalInArm = new Vector3f(0.6325f, 0.0f, 0.0f);
		Vector3f leftComLocal = new Vector3f(0.6875f, 0.78125f, 0.0f);
		Vector3f leftComOffsetFromShoulder = new Vector3f(leftComLocal).sub(leftShoulderAnchorLocalInArm);
		Vector3f leftShoulderWorld = new Vector3f(-0.6325f, shoulderY, 0.0f);
		RigidBodyPart leftArm = new RigidBodyPart(
			2, "left_arm", RigidBodyPart.PartRole.ARM,
			raisedArmRot.transform(leftComOffsetFromShoulder, new Vector3f()).add(leftShoulderWorld),
			new Quaternionf(raisedArmRot),
			new Vector3f(0.125f, 0.9375f, 0.1875f), new Vector3f(leftComLocal).negate(), 65.0f
		);

		sim.addPart(body, true);
		sim.addPart(rightArm, false);
		sim.addPart(leftArm, false);
		sim.addJoint(new RagdollJoint(
			body, rightArm, rightShoulderWorld, raisedArmRot.transform(new Vector3f(0.0f, 1.0f, 0.0f)),
			mcRot, mcRot, new Vector3f(0.0f, -1.0f, 0.0f),
			-1.38f, 0.55f, -0.14f, 0.58f, -0.30f, 0.30f, 0.90f, 1.04f
		));
		sim.addJoint(new RagdollJoint(
			body, leftArm, leftShoulderWorld, raisedArmRot.transform(new Vector3f(0.0f, 1.0f, 0.0f)),
			mcRot, mcRot, new Vector3f(0.0f, -1.0f, 0.0f),
			-1.38f, 0.55f, -0.58f, 0.14f, -0.30f, 0.30f, 0.90f, 1.04f
		));
		sim.finalizeRestPose();
		sim.configureEuphoriaReflex(new Vector3f(0.0f, 0.0f, 1.0f), 0.78f, true, 99L);
		sim.applyRadialExplosion(new Vector3f(0.0f, 0.8f, -1.0f), 5.0f, 14.0f, 99L);

		WorldCollider floor = flatFloor(0.6f);
		float maxShoulderGap = 0.0f;
		Vector3f sBody = new Vector3f();
		Vector3f sArm = new Vector3f();
		for (int i = 0; i < 180; i++) {
			sim.step(1.0f / 60.0f, floor);
			for (RagdollJoint joint : sim.getJoints()) {
				joint.parent.rot.transform(joint.anchorLocalParent, sBody).add(joint.parent.pos);
				joint.child.rot.transform(joint.anchorLocalChild, sArm).add(joint.child.pos);
				maxShoulderGap = Math.max(maxShoulderGap, sBody.distance(sArm));
			}
		}

		assertTrue(maxShoulderGap < 0.04f,
			"Iron Golem shoulder sockets must remain tightly pinned without detaching; max gap=" + maxShoulderGap);
	}

	@Test
	void corpsesStackVerticallyAndWakeWhenBottomSupportDisappears() {
		PhysicsConfig cfg = PhysicsConfig.fromPreset(PhysicsConfig.Preset.GTA4_SOURCE);
		CorpsePileSolver pileSolver = new CorpsePileSolver();
		WorldCollider floor = flatFloor(0.6f);

		// Bottom corpse falls onto y=0 floor first and settles asleep
		RagdollSimulation c1 = buildHumanoid(cfg, 0.1f);
		c1.applyImpulseAtPoint(new Vector3f(0.0f, 1.4f, 0.0f), new Vector3f(0.0f, -15.0f, 55.0f), 0.55f);
		for (int f = 0; f < 180; f++) {
			pileSolver.stepWorld(List.of(c1), 1.0f / 60.0f, floor);
		}
		assertTrue(c1.isSleeping(), "Bottom corpse should settle asleep before second corpse arrives");
		float c1BaseY = c1.getRootPart().pos.y;

		// Drop second corpse directly onto the settled first corpse
		RagdollSimulation c2 = buildHumanoid(cfg, c1BaseY + 1.0f);
		c2.applyImpulseAtPoint(new Vector3f(0.0f, c1BaseY + 2.2f, 0.0f), new Vector3f(2.0f, -12.0f, 45.0f), 0.55f);
		List<RagdollSimulation> twoCorpses = List.of(c1, c2);
		for (int f = 0; f < 260; f++) {
			pileSolver.stepWorld(twoCorpses, 1.0f / 60.0f, floor);
		}

		float c2StackedY = c2.getRootPart().pos.y;
		assertTrue(Float.isFinite(c2StackedY), "Top corpse Y must remain finite");
		assertTrue(c2StackedY > c1.getRootPart().pos.y + 0.15f,
			"Second corpse must stack clearly above first corpse instead of clipping through (c1="
				+ c1.getRootPart().pos + ", c2=" + c2.getRootPart().pos + ")");
		assertTrue(c1.isSleeping() && c2.isSleeping(),
			"Stacked two-corpse pile should come to rest cleanly without jitter: "
				+ describeSleepState("c1", c1) + "; " + describeSleepState("c2", c2));

		// Removing supporting bottom corpse must wake upper corpse so it drops onto the floor rather than floating
		for (int f = 0; f < 180; f++) {
			pileSolver.stepWorld(List.of(c2), 1.0f / 60.0f, floor);
		}
		assertTrue(c2.getRootPart().pos.y < c2StackedY - 0.10f,
			"Upper corpse should wake and drop down when supporting corpse disappears (before="
				+ c2StackedY + ", after=" + c2.getRootPart().pos.y + ")");
	}

	@Test
	void sleepingCorpseWakesImmediatelyWhenPartialBlockUnderHeadRemoved() {
		PhysicsConfig cfg = PhysicsConfig.fromPreset(PhysicsConfig.Preset.GTA4_SOURCE);
		RagdollSimulation sim = buildHumanoid(cfg, 0.05f);
		sim.applyImpulseAtPoint(new Vector3f(0.0f, 1.5f, -0.1f), new Vector3f(0.0f, -15.0f, 75.0f), 0.38f);

		// Two 1x1 glass blocks spanning Z in [-1, 0] and [0, 1.5] under the fallen corpse
		java.util.concurrent.atomic.AtomicBoolean headBlockPresent = new java.util.concurrent.atomic.AtomicBoolean(true);
		WorldCollider glassFloor = (minX, minY, minZ, maxX, maxY, maxZ, out) -> {
			if (minY < 0.0 && maxY > -1.0) {
				out.add(new WorldCollider.ColliderBox(-1.5, -1.0, -1.5, 1.5, 0.0, 0.65, 0.6f));
				if (headBlockPresent.get()) {
					out.add(new WorldCollider.ColliderBox(-1.5, -1.0, 0.65, 1.5, 0.0, 2.5, 0.6f));
				}
			}
		};

		for (int f = 0; f < 240; f++) {
			sim.step(1.0f / 60.0f, glassFloor);
		}
		assertTrue(sim.isSleeping(), "Corpse should sleep on the two-block glass floor before breaking");

		RigidBodyPart head = sim.getParts().get(1);
		float headYBefore = head.pos.y;
		// Verify head is resting above the removable block
		assertTrue(head.pos.z > 0.65f, "Head should rest over the removable glass block, z=" + head.pos.z);

		// Remove ONLY the block under the head while keeping the torso/leg block intact
		headBlockPresent.set(false);
		sim.step(1.0f / 60.0f, glassFloor);
		assertFalse(sim.isSleeping(), "Sleeping corpse MUST wake on the very next frame when partial support under head disappears");

		for (int f = 0; f < 90; f++) {
			sim.step(1.0f / 60.0f, glassFloor);
		}
		assertTrue(Float.isFinite(head.pos.y), "Head position must stay finite after partial floor removal");
		assertTrue(head.pos.y < headYBefore - 0.15f,
			"Unsupported head should droop/drop into the hole instead of hovering (before=" + headYBefore + ", after=" + head.pos.y + ")");
	}

	@Test
	void midStrideZombieWithLimbSpreadSettlesWithoutTwitchingOrSplits() {
		PhysicsConfig cfg = PhysicsConfig.fromPreset(PhysicsConfig.Preset.GTA4_SOURCE);
		RagdollSimulation sim = new RagdollSimulation(cfg);

		RigidBodyPart body = new RigidBodyPart(
			0, "body", RigidBodyPart.PartRole.CORE,
			new Vector3f(0.0f, 1.125f, 0.0f), new Quaternionf(),
			new Vector3f(0.25f, 0.375f, 0.125f), new Vector3f(0.0f, 0.375f, 0.0f), 32.0f
		);
		RigidBodyPart head = new RigidBodyPart(
			1, "head", RigidBodyPart.PartRole.HEAD,
			new Vector3f(0.0f, 1.75f, 0.0f), new Quaternionf(),
			new Vector3f(0.25f, 0.25f, 0.25f), new Vector3f(0.0f, -0.25f, 0.0f), 9.0f
		);
		Quaternionf leftStrideRot = new Quaternionf().rotateX(0.32f);
		Quaternionf rightStrideRot = new Quaternionf().rotateX(-0.32f);
		Vector3f leftComOffset = leftStrideRot.transform(new Vector3f(0.0f, -0.375f, 0.0f));
		Vector3f rightComOffset = rightStrideRot.transform(new Vector3f(0.0f, -0.375f, 0.0f));
		RigidBodyPart leftLeg = new RigidBodyPart(
			2, "left_leg", RigidBodyPart.PartRole.LEG,
			new Vector3f(0.119f, 0.75f, 0.0f).add(leftComOffset), leftStrideRot,
			new Vector3f(0.125f, 0.375f, 0.125f), new Vector3f(0.0f, 0.375f, 0.0f), 10.5f
		);
		RigidBodyPart rightLeg = new RigidBodyPart(
			3, "right_leg", RigidBodyPart.PartRole.LEG,
			new Vector3f(-0.119f, 0.75f, 0.0f).add(rightComOffset), rightStrideRot,
			new Vector3f(0.125f, 0.375f, 0.125f), new Vector3f(0.0f, 0.375f, 0.0f), 10.5f
		);

		sim.addPart(body, true);
		sim.addPart(head, false);
		sim.addPart(leftLeg, false);
		sim.addPart(rightLeg, false);

		Quaternionf neutral = new Quaternionf();
		sim.addJoint(new RagdollJoint(
			body, head, new Vector3f(0.0f, 1.50f, 0.0f), new Vector3f(0.0f, 1.0f, 0.0f),
			neutral, neutral, new Vector3f(0.0f, 1.0f, 0.0f),
			-0.62f, 0.72f, -0.52f, 0.52f, -0.75f, 0.75f, 0.90f, 0.90f
		));
		sim.addJoint(new RagdollJoint(
			body, leftLeg, new Vector3f(0.119f, 0.75f, 0.0f), new Vector3f(0.0f, -1.0f, 0.0f),
			neutral, neutral, new Vector3f(0.0f, -1.0f, 0.0f),
			-1.42f, 0.44f, -0.22f, 0.06f, -0.18f, 0.18f, 0.64f, 0.88f
		));
		sim.addJoint(new RagdollJoint(
			body, rightLeg, new Vector3f(-0.119f, 0.75f, 0.0f), new Vector3f(0.0f, -1.0f, 0.0f),
			neutral, neutral, new Vector3f(0.0f, -1.0f, 0.0f),
			-1.42f, 0.44f, -0.06f, 0.22f, -0.18f, 0.18f, 0.64f, 0.88f
		));
		sim.addLimbSpreadConstraint(new RagdollSimulation.LimbSpreadConstraint(
			leftLeg, rightLeg, body, neutral, neutral, neutral, new Vector3f(0.0f, 1.0f, 0.0f), 0.64f
		));
		sim.finalizeRestPose();

		sim.configureEuphoriaReflex(new Vector3f(0.0f, 0.0f, 1.0f), 0.58f, false, 1234L);
		sim.applyImpulseAtPoint(new Vector3f(0.04f, 1.24f, -0.1f), new Vector3f(10.0f, 18.0f, 190.0f), 0.38f);

		WorldCollider floor = flatFloor(0.6f);
		float maxSpread = 0.0f;
		float maxLateSpeed = 0.0f;
		Vector3f legAxisA = new Vector3f();
		Vector3f legAxisB = new Vector3f();
		for (int f = 0; f < 240; f++) {
			sim.step(1.0f / 60.0f, floor);
			leftLeg.rot.transform(new Vector3f(0.0f, -1.0f, 0.0f), legAxisA).normalize();
			rightLeg.rot.transform(new Vector3f(0.0f, -1.0f, 0.0f), legAxisB).normalize();
			float dot = Math.max(-1.0f, Math.min(1.0f, legAxisA.dot(legAxisB)));
			float spread = (float) Math.acos(dot);
			maxSpread = Math.max(maxSpread, spread);
			if (f >= 150) {
				for (RigidBodyPart p : sim.getParts()) {
					maxLateSpeed = Math.max(maxLateSpeed, p.vel.length());
				}
			}
		}

		assertTrue(sim.isSleeping(), "Mid-stride zombie must settle asleep cleanly without twitching: " + describeSleepState("z", sim));
		assertTrue(maxSpread <= 0.72f, "Legs must never split apart; maxSpread=" + maxSpread);
		assertTrue(maxLateSpeed < 0.25f, "Late resting speed must stay calm without twitch spikes; maxLateSpeed=" + maxLateSpeed);
	}

	@Test
	void frontalSwordHitProducesNaturalHipBendNotRigidPlank() {
		PhysicsConfig cfg = PhysicsConfig.fromPreset(PhysicsConfig.Preset.GTA4_SOURCE);
		RagdollSimulation sim = buildHumanoid(cfg, 0.0f);
		RigidBodyPart body = sim.getParts().get(0);
		RigidBodyPart rightLeg = sim.getParts().get(4);
		RigidBodyPart leftLeg = sim.getParts().get(5);
		Quaternionf neutral = new Quaternionf();
		sim.addLimbSpreadConstraint(new RagdollSimulation.LimbSpreadConstraint(
			leftLeg, rightLeg, body, neutral, neutral, neutral, new Vector3f(0.0f, 1.0f, 0.0f), 0.64f
		));
		sim.finalizeRestPose();

		sim.configureEuphoriaReflex(new Vector3f(0.0f, 0.0f, 1.0f), 0.58f, false, 77L);
		sim.applyImpulseAtPoint(new Vector3f(0.06f, 1.24f, -0.1f), new Vector3f(0.0f, 22.0f, 240.0f), 0.38f);

		WorldCollider floor = flatFloor(0.6f);
		float maxHipBend = 0.0f;
		float maxSpread = 0.0f;
		Vector3f bodyUp = new Vector3f();
		Vector3f legUpL = new Vector3f();
		Vector3f legUpR = new Vector3f();
		for (int f = 0; f < 90; f++) {
			sim.step(1.0f / 60.0f, floor);
			body.rot.transform(new Vector3f(0.0f, 1.0f, 0.0f), bodyUp).normalize();
			leftLeg.rot.transform(new Vector3f(0.0f, 1.0f, 0.0f), legUpL).normalize();
			rightLeg.rot.transform(new Vector3f(0.0f, 1.0f, 0.0f), legUpR).normalize();
			float bendL = (float) Math.acos(Math.max(-1.0f, Math.min(1.0f, bodyUp.dot(legUpL))));
			float bendR = (float) Math.acos(Math.max(-1.0f, Math.min(1.0f, bodyUp.dot(legUpR))));
			maxHipBend = Math.max(maxHipBend, Math.max(bendL, bendR));
			float spread = (float) Math.acos(Math.max(-1.0f, Math.min(1.0f, legUpL.dot(legUpR))));
			maxSpread = Math.max(maxSpread, spread);
		}

		assertTrue(maxHipBend > 0.16f, "Frontal hit should produce natural torso/leg bend rather than rigid plank; maxHipBend=" + maxHipBend);
		assertTrue(maxSpread <= 0.72f, "Hip spread must remain bounded against splits; maxSpread=" + maxSpread);
	}

	@Test
	void groundedMeleeImpulseCollapsesHeavilyWithoutBackflipOrLongLaunch() {
		PhysicsConfig cfg = PhysicsConfig.fromPreset(PhysicsConfig.Preset.GTA4_EUPHORIA);
		RagdollSimulation sim = buildHumanoid(cfg, 0.0f);
		RigidBodyPart body = sim.getParts().get(0);
		RigidBodyPart rightLeg = sim.getParts().get(4);
		RigidBodyPart leftLeg = sim.getParts().get(5);
		Quaternionf neutral = new Quaternionf();
		sim.addLimbSpreadConstraint(new RagdollSimulation.LimbSpreadConstraint(
			leftLeg, rightLeg, body, neutral, neutral, neutral, new Vector3f(0.0f, 1.0f, 0.0f), 0.64f
		));
		sim.finalizeRestPose();

		// Simulate grounded melee kill (~2.8 m/s initial + residual upper-chest impulse capped at 3.8 rad/s)
		sim.setInitialVelocity(new Vector3f(0.0f, 0.15f, 2.6f));
		sim.configureEuphoriaReflex(new Vector3f(0.0f, 0.08f, 1.0f), 0.62f, false, 314L);
		sim.applyImpulseAtPoint(
			new Vector3f(0.06f, 1.25f, -0.08f),
			new Vector3f(0.0f, 0.14f * sim.getTotalMass(), 1.4f * sim.getTotalMass()),
			0.48f,
			3.8f
		);

		WorldCollider floor = flatFloor(0.6f);
		float maxBodyY = body.pos.y;
		float maxAngSpeed = 0.0f;
		float maxZ = body.pos.z;
		for (int f = 0; f < 180; f++) {
			sim.step(1.0f / 60.0f, floor);
			maxBodyY = Math.max(maxBodyY, body.pos.y);
			maxAngSpeed = Math.max(maxAngSpeed, body.angVel.length());
			maxZ = Math.max(maxZ, body.pos.z);
		}

		assertTrue(maxBodyY < 1.28f, "Heavy melee collapse must stay grounded instead of launching upward; maxBodyY=" + maxBodyY);
		assertTrue(maxAngSpeed < 5.5f, "Melee kill must not trigger cartoon backflip spin; maxAngSpeed=" + maxAngSpeed);
		assertTrue(maxZ > 0.55f && maxZ < 3.6f, "Corpse should carry clear weight and stop within ~1-3.5 blocks; maxZ=" + maxZ);
	}

	@Test
	void bloodWallDripClipperDetectsExposedLedgeAndClipsAtLowerStep() {
		// (a) Stone-brick ledge with stacked wall below + adjacent same-height interior block on -X
		List<WorldCollider.ColliderBox> ledgeWorld = List.of(
			new WorldCollider.ColliderBox(0.0, 0.0, 0.0, 1.0, 1.0, 1.0, 0.6f),   // ledge top
			new WorldCollider.ColliderBox(0.0, -1.0, 0.0, 1.0, 0.0, 1.0, 0.6f),  // wall below ledge
			new WorldCollider.ColliderBox(-1.0, 0.0, 0.0, 0.0, 1.0, 1.0, 0.6f)   // interior neighbor on -X
		);
		java.util.ArrayList<BloodWallDripClipper.WallDripPatch> earlyDrips = new java.util.ArrayList<>();
		java.util.ArrayList<BloodWallDripClipper.WallDripPatch> lateDrips = new java.util.ArrayList<>();
		BloodWallDripClipper.clipWallDrips(0.85, 1.0, 0.5, 0.55f, 0.65f, 1.2f, ledgeWorld, earlyDrips);
		BloodWallDripClipper.clipWallDrips(0.85, 1.0, 0.5, 0.55f, 0.65f, 6.0f, ledgeWorld, lateDrips);

		assertTrue(earlyDrips.stream().anyMatch(p -> p.nx() > 0.5f), "Exposed +X cliff edge should emit wall drip");
		assertTrue(earlyDrips.stream().noneMatch(p -> p.nx() < -0.5f), "Interior -X edge with neighbor block must not emit drip");
		float earlyDrop = earlyDrips.stream().filter(p -> p.nx() > 0.5f).map(p -> p.yTop() - p.yBottom()).findFirst().orElse(0.0f);
		float lateDrop = lateDrips.stream().filter(p -> p.nx() > 0.5f).map(p -> p.yTop() - p.yBottom()).findFirst().orElse(0.0f);
		assertTrue(lateDrop > earlyDrop + 0.05f, "Wall drip should creep downward slowly over time (early=" + earlyDrop + ", late=" + lateDrop + ")");

		// (b) Lower protruding stair step at y=0.5 clips yBottom cleanly
		List<WorldCollider.ColliderBox> stepWorld = List.of(
			new WorldCollider.ColliderBox(0.0, 0.0, 0.0, 1.0, 1.0, 1.0, 0.6f),
			new WorldCollider.ColliderBox(1.0, 0.0, 0.0, 2.0, 0.5, 1.0, 0.6f)
		);
		java.util.ArrayList<BloodWallDripClipper.WallDripPatch> stepDrips = new java.util.ArrayList<>();
		BloodWallDripClipper.clipWallDrips(0.88, 1.0, 0.5, 0.60f, 0.70f, 8.0f, stepWorld, stepDrips);
		BloodWallDripClipper.WallDripPatch stepPatch = stepDrips.stream().filter(p -> p.nx() > 0.5f).findFirst().orElse(null);
		assertNotNull(stepPatch, "Upper step edge overflowing above lower step should emit drip");
		assertTrue(stepPatch.yBottom() >= 0.5f, "Drip must stop at lower step top surface; yBottom=" + stepPatch.yBottom());
		assertFalse(stepPatch.reachedAirBottom(), "Step-blocked drip must not trigger overhang air dripping");

		// (c) Single overhanging stone block with air below sets reachedAirBottom=true and clamps to box.minY()
		List<WorldCollider.ColliderBox> overhangWorld = List.of(
			new WorldCollider.ColliderBox(0.0, 0.5, 0.0, 1.0, 1.0, 1.0, 0.6f)
		);
		java.util.ArrayList<BloodWallDripClipper.WallDripPatch> overhangDrips = new java.util.ArrayList<>();
		BloodWallDripClipper.clipWallDrips(0.88, 1.0, 0.5, 0.60f, 0.70f, 8.0f, overhangWorld, overhangDrips);
		BloodWallDripClipper.WallDripPatch ovPatch = overhangDrips.stream().filter(p -> p.nx() > 0.5f).findFirst().orElse(null);
		assertNotNull(ovPatch, "Overhanging ledge should emit wall drip");
		assertEquals(0.5f, ovPatch.yBottom(), 1e-4f, "Overhang drip must stop cleanly at block bottom");
		assertTrue(ovPatch.reachedAirBottom(), "Overhang drip hitting air bottom should set reachedAirBottom=true");
	}

	private static String describeSleepState(String label, RagdollSimulation sim) {
		StringBuilder sb = new StringBuilder(label).append("(sleep=").append(sim.isSleeping());
		for (RigidBodyPart p : sim.getParts()) {
			float lv = p.vel.length();
			float av = p.angVel.length();
			if (lv > 0.02f || av > 0.08f) {
				sb.append(", ").append(p.name).append(":v=").append(String.format("%.3f", lv))
					.append("/w=").append(String.format("%.3f", av)).append("@y=").append(String.format("%.3f", p.pos.y));
			}
		}
		return sb.append(")").toString();
	}
}
