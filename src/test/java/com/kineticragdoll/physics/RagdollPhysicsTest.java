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
			-1.50f, 0.44f, -0.32f, 0.10f, -0.24f, 0.24f, 0.75f, 0.96f
		));
		sim.addJoint(new RagdollJoint(
			body, rightLeg, new Vector3f(0.119f, startY + 0.75f, 0.0f), new Vector3f(0.0f, -1.0f, 0.0f),
			-1.50f, 0.44f, -0.10f, 0.32f, -0.24f, 0.24f, 0.75f, 0.96f
		));
		sim.finalizeRestPose();
		sim.configureEuphoriaReflex(new Vector3f(0.0f, 0.0f, 1.0f), 0.55f, true, 77L);

		body.vel.set(0.0f, -5.5f, 2.5f);
		leftLeg.angVel.set(0.0f, 0.0f, -14.0f);
		rightLeg.angVel.set(0.0f, 0.0f, 14.0f);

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

		assertTrue(maxObservedSpreadRad < 0.78f,
			"Zombie legs must never split apart laterally; max spread rad=" + maxObservedSpreadRad);
		float restingSpread = (float) Math.acos(Math.max(-1.0f, Math.min(1.0f, dirLeft.dot(dirRight))));
		assertTrue(restingSpread < 0.70f,
			"Resting leg spread must remain natural without splits, got rad=" + restingSpread);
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

		// Drop second corpse directly on top of the settled first corpse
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
				+ c1.getRootPart().pos + ", c2=" + c2.getRootPart().pos + ", c1Sleep=" + c1.isSleeping() + ", c2Sleep=" + c2.isSleeping() + ")");
		assertTrue(c1.isSleeping() && c2.isSleeping(),
			"Stacked two-corpse pile should come to rest cleanly without jitter: "
				+ describeSleepState("c1", c1) + "; " + describeSleepState("c2", c2));

		// Removing bottom corpse must wake upper corpse so it collapses onto the floor rather than floating
		for (int f = 0; f < 180; f++) {
			pileSolver.stepWorld(List.of(c2), 1.0f / 60.0f, floor);
		}
		assertFalse(c2.getRootPart().pos.y > c1BaseY + 0.08f,
			"Upper corpse should wake and drop down when supporting corpse disappears, got y=" + c2.getRootPart().pos.y);

		// Verify 3-corpse vertical stacking and support-loss wakeup inside a contained 1.16m x 2.2m pit
		CorpsePileSolver corridorSolver = new CorpsePileSolver();
		WorldCollider corridor = (minX, minY, minZ, maxX, maxY, maxZ, out) -> {
			if (minY < 0.0 && maxY > -1.0) {
				out.add(new WorldCollider.ColliderBox(-10.0, -1.0, -10.0, 10.0, 0.0, 10.0, 0.6f));
			}
			if (maxY > 0.0) {
				if (minX < -0.58) {
					out.add(new WorldCollider.ColliderBox(-2.0, 0.0, -2.0, -0.58, 4.0, 3.0, 0.6f));
				}
				if (maxX > 0.58) {
					out.add(new WorldCollider.ColliderBox(0.58, 0.0, -2.0, 2.0, 4.0, 3.0, 0.6f));
				}
				if (minZ < -0.75) {
					out.add(new WorldCollider.ColliderBox(-2.0, 0.0, -2.0, 2.0, 4.0, -0.75, 0.6f));
				}
				if (maxZ > 1.45) {
					out.add(new WorldCollider.ColliderBox(-2.0, 0.0, 1.45, 2.0, 4.0, 3.0, 0.6f));
				}
			}
		};
		RagdollSimulation p1 = buildHumanoid(cfg, 0.1f);
		p1.applyImpulseAtPoint(new Vector3f(0.0f, 1.4f, 0.0f), new Vector3f(0.0f, -15.0f, 55.0f), 0.55f);
		for (int f = 0; f < 180; f++) {
			corridorSolver.stepWorld(List.of(p1), 1.0f / 60.0f, corridor);
		}
		RagdollSimulation p2 = buildHumanoid(cfg, p1.getRootPart().pos.y + 1.0f);
		p2.applyImpulseAtPoint(new Vector3f(0.0f, p1.getRootPart().pos.y + 2.2f, 0.0f), new Vector3f(2.0f, -12.0f, 45.0f), 0.55f);
		for (int f = 0; f < 220; f++) {
			corridorSolver.stepWorld(List.of(p1, p2), 1.0f / 60.0f, corridor);
		}
		RagdollSimulation p3 = buildHumanoid(cfg, p2.getRootPart().pos.y + 1.0f);
		p3.applyImpulseAtPoint(new Vector3f(0.0f, p2.getRootPart().pos.y + 2.2f, 0.0f), new Vector3f(-2.0f, -12.0f, 40.0f), 0.55f);
		for (int f = 0; f < 220; f++) {
			corridorSolver.stepWorld(List.of(p1, p2, p3), 1.0f / 60.0f, corridor);
		}
		float p2StackedY = p2.getRootPart().pos.y;
		float p3StackedY = p3.getRootPart().pos.y;
		assertTrue(p2StackedY > p1.getRootPart().pos.y + 0.15f,
			"Second corridor corpse must stack above first (p1Y=" + p1.getRootPart().pos.y + ", p2Y=" + p2StackedY + ")");
		assertTrue(p3StackedY > p2StackedY + 0.15f,
			"Third corridor corpse must stack atop second corpse (p2Y=" + p2StackedY + ", p3Y=" + p3StackedY + ")");

		for (int f = 0; f < 180; f++) {
			corridorSolver.stepWorld(List.of(p3), 1.0f / 60.0f, corridor);
		}
		assertTrue(p3.getRootPart().pos.y < p2StackedY - 0.10f,
			"Third corpse should collapse to the floor when lower corpses are removed, got y=" + p3.getRootPart().pos.y);
	}

	@Test
	void sleepingCorpseWakesImmediatelyWhenPartialBlockUnderHeadRemoved() {
		PhysicsConfig cfg = PhysicsConfig.fromPreset(PhysicsConfig.Preset.GTA4_SOURCE);
		RagdollSimulation sim = buildHumanoid(cfg, 0.05f);
		sim.applyImpulseAtPoint(new Vector3f(0.0f, 1.5f, -0.1f), new Vector3f(0.0f, -15.0f, 75.0f), 0.38f);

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
		assertTrue(head.pos.z > 0.65f, "Head should rest over the removable glass block, z=" + head.pos.z);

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
	void bloodWallDripClipperDetectsExposedLedgeAndClipsAtLowerStep() {
		List<WorldCollider.ColliderBox> ledgeWorld = List.of(
			new WorldCollider.ColliderBox(0.0, 0.0, 0.0, 1.0, 1.0, 1.0, 0.6f),
			new WorldCollider.ColliderBox(0.0, -1.0, 0.0, 1.0, 0.0, 1.0, 0.6f),
			new WorldCollider.ColliderBox(-1.0, 0.0, 0.0, 0.0, 1.0, 1.0, 0.6f)
		);
		java.util.ArrayList<BloodWallDripClipper.WallDripPatch> earlyDrips = new java.util.ArrayList<>();
		java.util.ArrayList<BloodWallDripClipper.WallDripPatch> lateDrips = new java.util.ArrayList<>();
		BloodWallDripClipper.clipWallDrips(0.85, 1.0, 0.5, 0.55f, 0.65f, 1.2f, ledgeWorld, earlyDrips);
		BloodWallDripClipper.clipWallDrips(0.85, 1.0, 0.5, 0.55f, 0.65f, 6.0f, ledgeWorld, lateDrips);

		assertTrue(earlyDrips.stream().anyMatch(p -> p.nx() > 0.5f), "Exposed +X cliff edge should emit wall drip");
		assertTrue(earlyDrips.stream().noneMatch(p -> p.nx() < -0.5f), "Interior -X edge with neighbor block must not emit drip");
		float earlyDrop = earlyDrips.stream().filter(p -> p.nx() > 0.5f).map(p -> p.yTop() - p.yBottom()).findFirst().orElse(0.0f);
		float lateDrop = lateDrips.stream().filter(p -> p.nx() > 0.5f).map(p -> p.yTop() - p.yBottom()).findFirst().orElse(0.0f);
		assertTrue(lateDrop > earlyDrop + 0.05f, "Wall drip should creep downward slowly over time");

		List<WorldCollider.ColliderBox> stepWorld = List.of(
			new WorldCollider.ColliderBox(0.0, 0.0, 0.0, 1.0, 1.0, 1.0, 0.6f),
			new WorldCollider.ColliderBox(1.0, 0.0, 0.0, 2.0, 0.5, 1.0, 0.6f)
		);
		java.util.ArrayList<BloodWallDripClipper.WallDripPatch> stepDrips = new java.util.ArrayList<>();
		BloodWallDripClipper.clipWallDrips(0.88, 1.0, 0.5, 0.60f, 0.70f, 8.0f, stepWorld, stepDrips);
		BloodWallDripClipper.WallDripPatch stepPatch = stepDrips.stream().filter(p -> p.nx() > 0.5f).findFirst().orElse(null);
		assertNotNull(stepPatch, "Upper step edge overflowing above lower step should emit drip");
		assertTrue(stepPatch.yBottom() >= 0.5f, "Drip must stop at lower step top surface");
		assertFalse(stepPatch.reachedAirBottom(), "Step-blocked drip must not trigger overhang air dripping");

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

	@Test
	void pillagerCrossbowAimArmStaysOutsideTorsoUnderCollapse() {
		PhysicsConfig cfg = PhysicsConfig.fromPreset(PhysicsConfig.Preset.GTA4_SOURCE);
		RagdollSimulation sim = new RagdollSimulation(cfg);
		Quaternionf neutral = new Quaternionf().rotationZ((float) Math.PI); // MC scale(-1,-1,1)

		RigidBodyPart body = new RigidBodyPart(
			0, "body", RigidBodyPart.PartRole.CORE,
			new Vector3f(0.0f, 1.125f, 0.0f), new Quaternionf(neutral),
			new Vector3f(0.25f, 0.375f, 0.1875f), new Vector3f(0.0f, -0.375f, 0.0f), 32.0f
		);
		Quaternionf aimLeftRot = new Quaternionf(neutral).rotateZYX(0.0f, 0.35f, -1.55f);
		Vector3f comLocal = new Vector3f(0.0625f, 0.25f, 0.0f);
		Vector3f shoulderWorld = new Vector3f(-0.3125f, 1.375f, 0.0f);
		Vector3f armComWorld = aimLeftRot.transform(comLocal, new Vector3f()).add(shoulderWorld);
		RigidBodyPart leftArm = new RigidBodyPart(
			1, "left_arm", RigidBodyPart.PartRole.ARM,
			armComWorld, aimLeftRot,
			new Vector3f(0.125f, 0.375f, 0.125f), new Vector3f(comLocal).negate(), 6.5f
		);

		sim.addPart(body, true);
		sim.addPart(leftArm, false);
		Vector3f twistLocal = new Vector3f(comLocal).normalize();
		sim.addJoint(new RagdollJoint(
			body, leftArm, shoulderWorld,
			aimLeftRot.transform(twistLocal, new Vector3f()).normalize(),
			neutral, neutral,
			neutral.transform(twistLocal, new Vector3f()).normalize(),
			-2.05f, 0.72f, -1.85f, 0.18f, -0.75f, 0.75f, 0.56f, 0.85f
		));
		sim.finalizeRestPose();
		leftArm.angVel.set(0.0f, 0.0f, 8.0f);
		sim.applyImpulseAtPoint(new Vector3f(-0.35f, 1.25f, 0.1f), new Vector3f(60.0f, -10.0f, 20.0f), 0.35f);

		WorldCollider floor = flatFloor(0.6f);
		for (int f = 0; f < 180; f++) {
			sim.step(1.0f / 60.0f, floor);
		}
		Vector3f armLocalInBody = body.rot.transformInverse(new Vector3f(leftArm.pos).sub(body.pos));
		assertTrue(armLocalInBody.x > 0.10f,
			"Crossbow-aiming left_arm must not clip straight through torso center; armLocalInBody=" + armLocalInBody);
	}

	@Test
	void jointSeamResolverSealsBentHipCrackWithoutMutatingPhysics() {
		PhysicsConfig cfg = PhysicsConfig.fromPreset(PhysicsConfig.Preset.GTA4_SOURCE);
		RagdollSimulation sim = new RagdollSimulation(cfg);
		Quaternionf mcRot = new Quaternionf().rotationZ((float) Math.PI);

		RigidBodyPart body = new RigidBodyPart(
			0, "body", RigidBodyPart.PartRole.CORE,
			new Vector3f(0.0f, 1.125f, 0.0f), new Quaternionf(mcRot),
			new Vector3f(0.25f, 0.375f, 0.125f), new Vector3f(0.0f, -0.375f, 0.0f), 32.0f
		);
		RigidBodyPart rightLeg = new RigidBodyPart(
			1, "right_leg", RigidBodyPart.PartRole.LEG,
			new Vector3f(0.119f, 0.375f, 0.0f), new Quaternionf(mcRot),
			new Vector3f(0.125f, 0.375f, 0.125f), new Vector3f(0.0f, -0.375f, 0.0f), 10.5f
		);
		sim.addPart(body, true);
		sim.addPart(rightLeg, false);
		sim.addJoint(new RagdollJoint(
			body, rightLeg, new Vector3f(0.119f, 0.75f, 0.0f), new Vector3f(0.0f, -1.0f, 0.0f),
			-1.50f, 0.44f, -0.10f, 0.32f, -0.24f, 0.24f, 0.75f, 0.96f
		));

		float[] forwardDegs = {0.0f, 30.0f, 60.0f, 85.0f};
		Vector3f torsoRearBottom = new Vector3f(0.119f, 0.75f, 0.125f);
		for (float deg : forwardDegs) {
			float rad = (float) Math.toRadians(deg);
			Quaternionf bendWorld = new Quaternionf().rotationX(rad);
			rightLeg.rot.set(bendWorld).mul(mcRot).normalize();
			Vector3f pulledHip = new Vector3f(0.119f, 0.72f, 0.01f);
			Vector3f comOffset = rightLeg.rot.transform(new Vector3f(0.0f, 0.375f, 0.0f));
			rightLeg.pos.set(pulledHip).add(comOffset);

			Vector3f savedBodyPos = new Vector3f(body.pos);
			Vector3f savedLegPos = new Vector3f(rightLeg.pos);
			Vector3f[] visualPivots = JointSeamResolver.computeVisualPivots(sim);

			assertEquals(savedBodyPos, body.pos);
			assertEquals(savedLegPos, rightLeg.pos);

			Vector3f rearTopWorld = rightLeg.rot.transform(new Vector3f(0.0f, 0.0f, 0.125f)).add(visualPivots[1]);
			Vector3f frontTopWorld = rightLeg.rot.transform(new Vector3f(0.0f, 0.0f, -0.125f)).add(visualPivots[1]);
			float rearCrackDist = rearTopWorld.distance(torsoRearBottom);
			assertTrue(rearCrackDist < 0.020f,
				"Bent leg rear-top corner at +" + deg + " deg forward must seal tightly; gap=" + rearCrackDist);
			assertTrue(frontTopWorld.z < 0.124f,
				"Front-top corner at +" + deg + " deg forward must stay strictly inside torso back face; z=" + frontTopWorld.z);
		}

		Vector3f torsoFrontBottom = new Vector3f(0.119f, 0.75f, -0.125f);
		rightLeg.rot.set(new Quaternionf().rotationX((float) Math.toRadians(-25.0f))).mul(mcRot).normalize();
		rightLeg.pos.set(0.119f, 0.75f, 0.0f).add(rightLeg.rot.transform(new Vector3f(0.0f, 0.375f, 0.0f)));
		Vector3f[] backPivots = JointSeamResolver.computeVisualPivots(sim);
		Vector3f frontTopBack = rightLeg.rot.transform(new Vector3f(0.0f, 0.0f, -0.125f)).add(backPivots[1]);
		assertTrue(frontTopBack.distance(torsoFrontBottom) < 0.015f);
	}

	@Test
	void fromAxisAngleRadMatchesJoml1108EvaluationOrder() {
		float[][] cases = {
			{0.31f, -0.77f, 0.56f, 1.23f},
			{-0.92f, 0.14f, 0.36f, -0.84f},
			{0.0f, 1.0f, 0.0f, 2.71f},
			{0.57735026f, 0.57735026f, 0.57735026f, 0.42f}
		};
		for (float[] c : cases) {
			Quaternionf actual = RotationUtils.fromAxisAngleRad(new Quaternionf(), c[0], c[1], c[2], c[3]);
			float half = c[3] / 2.0f;
			float sin = org.joml.Math.sin(half);
			float s = (1.0f / org.joml.Math.sqrt(c[0] * c[0] + c[1] * c[1] + c[2] * c[2])) * sin;
			assertEquals(Float.floatToIntBits(c[0] * s), Float.floatToIntBits(actual.x));
			assertEquals(Float.floatToIntBits(c[1] * s), Float.floatToIntBits(actual.y));
			assertEquals(Float.floatToIntBits(c[2] * s), Float.floatToIntBits(actual.z));
			assertEquals(Float.floatToIntBits(org.joml.Math.cosFromSin(sin, half)), Float.floatToIntBits(actual.w));
		}
	}

	@Test
	void tiledMinecraftFloorNeverCausesSeamCatapultOrMidCollapseBounce() {
		WorldCollider tiledFloor = (minX, minY, minZ, maxX, maxY, maxZ, out) -> {
			if (minY >= 0.0 || maxY <= -1.0) {
				return;
			}
			int x0 = (int) Math.floor(minX);
			int x1 = (int) Math.floor(maxX);
			int z0 = (int) Math.floor(minZ);
			int z1 = (int) Math.floor(maxZ);
			for (int bx = x0; bx <= x1; bx++) {
				for (int bz = z0; bz <= z1; bz++) {
					out.add(new WorldCollider.ColliderBox(bx, -1.0, bz, bx + 1.0, 0.0, bz + 1.0, 0.6f));
				}
			}
		};

		for (PhysicsConfig.Preset preset : new PhysicsConfig.Preset[]{PhysicsConfig.Preset.GTA4_SOURCE, PhysicsConfig.Preset.GTA4_EUPHORIA}) {
			PhysicsConfig cfg = PhysicsConfig.fromPreset(preset);
			java.util.Random rng = new java.util.Random(20261226L);
			float worstHop = 0.0f;
			float worstUpVy = 0.0f;
			for (int t = 0; t < 40; t++) {
				float ox = rng.nextFloat() * 2.0f;
				float oz = rng.nextFloat() * 2.0f;
				RagdollSimulation sim = buildHumanoid(cfg, 0.0f);
				for (RigidBodyPart p : sim.getParts()) {
					p.pos.x += ox;
					p.pos.z += oz;
					p.prevPos.set(p.pos);
				}
				float angle = rng.nextFloat() * (float) (Math.PI * 2.0);
				float hitRatio = 0.25f + rng.nextFloat() * 0.65f;
				float speed = 2.6f + rng.nextFloat() * 5.2f;
				Vector3f dir = new Vector3f((float) Math.cos(angle), -0.05f + rng.nextFloat() * 0.25f, (float) Math.sin(angle)).normalize();
				float kb = rng.nextFloat() * 4.5f;
				sim.setInitialVelocity(new Vector3f(dir.x * kb, Math.min(3.0f, kb * 0.4f), dir.z * kb));
				sim.configureEuphoriaReflex(dir, hitRatio, false, 1000L + t);
				Vector3f imp = new Vector3f(dir).mul(speed * 1.15f * sim.getTotalMass());
				imp.y += 0.65f * sim.getTotalMass();
				sim.applyImpulseAtPoint(new Vector3f(ox, hitRatio * 1.9f, oz), imp, 0.55f);

				boolean touchedGround = false;
				float minRootY = Float.POSITIVE_INFINITY;
				for (int f = 0; f < 180; f++) {
					sim.step(1.0f / 60.0f, tiledFloor);
					RigidBodyPart root = sim.getRootPart();
					if (!touchedGround && root.pos.y < 0.62f && root.vel.y <= 0.5f) {
						touchedGround = true;
						minRootY = root.pos.y;
					}
					if (touchedGround) {
						if (root.pos.y < minRootY) {
							minRootY = root.pos.y;
						} else {
							worstHop = Math.max(worstHop, root.pos.y - minRootY);
						}
						worstUpVy = Math.max(worstUpVy, root.vel.y);
					}
				}
			}
			assertTrue(worstHop < 0.12f,
				preset + " tiled 1x1x1 floor must never catapult corpses mid-collapse; worstHop=" + worstHop);
			assertTrue(worstUpVy < 2.2f,
				preset + " tiled 1x1x1 floor must suppress upward XPBD pop spikes; worstUpVy=" + worstUpVy);
		}
	}

	@Test
	void highAspectHipJointLimitsNeverLaunchHeavyBodiesViaRadialSnap() {
		PhysicsConfig cfg = PhysicsConfig.fromPreset(PhysicsConfig.Preset.GTA4_EUPHORIA);
		WorldCollider tiledFloor = (minX, minY, minZ, maxX, maxY, maxZ, out) -> {
			if (minY >= 0.0 || maxY <= -1.0) {
				return;
			}
			int x0 = (int) Math.floor(minX);
			int x1 = (int) Math.floor(maxX);
			int z0 = (int) Math.floor(minZ);
			int z1 = (int) Math.floor(maxZ);
			for (int bx = x0; bx <= x1; bx++) {
				for (int bz = z0; bz <= z1; bz++) {
					out.add(new WorldCollider.ColliderBox(bx, -1.0, bz, bx + 1.0, 0.0, bz + 1.0, 0.6f));
				}
			}
		};

		java.util.Random rng = new java.util.Random(777L);
		float worstHop = 0.0f;
		float worstUpVy = 0.0f;
		for (int t = 0; t < 20; t++) {
			float dropY = (t % 2 == 0) ? 0.0f : 3.5f;
			float ox = rng.nextFloat() * 2.0f;
			float oz = rng.nextFloat() * 2.0f;
			Quaternionf base = new Quaternionf().rotateY((float) Math.toRadians(rng.nextFloat() * 360.0f)).rotateZ((float) Math.PI);
			RagdollSimulation sim = new RagdollSimulation(cfg);
			RigidBodyPart body = new RigidBodyPart(0, "body", RigidBodyPart.PartRole.CORE,
				new Vector3f(ox, dropY + 1.50f, oz), new Quaternionf(base),
				new Vector3f(0.5625f, 0.50f, 0.34375f), new Vector3f(0.0f, -0.50f, 0.0f), 150.0f);
			RigidBodyPart rLeg = new RigidBodyPart(1, "right_leg", RigidBodyPart.PartRole.LEG,
				new Vector3f(ox + 0.25f, dropY + 0.50f, oz), new Quaternionf(base),
				new Vector3f(0.1875f, 0.50f, 0.15625f), new Vector3f(0.0f, -0.50f, 0.0f), 45.0f);
			RigidBodyPart lLeg = new RigidBodyPart(2, "left_leg", RigidBodyPart.PartRole.LEG,
				new Vector3f(ox - 0.25f, dropY + 0.50f, oz), new Quaternionf(base),
				new Vector3f(0.1875f, 0.50f, 0.15625f), new Vector3f(0.0f, -0.50f, 0.0f), 45.0f);
			sim.addPart(body, true);
			sim.addPart(rLeg, false);
			sim.addPart(lLeg, false);
			// 12:1 aspect-ratio hip cone (-1.20 flexion vs -0.10 adduction)
			sim.addJoint(new RagdollJoint(body, rLeg, new Vector3f(ox + 0.25f, dropY + 1.0f, oz), new Vector3f(0.0f, -1.0f, 0.0f),
				-1.20f, 0.40f, -0.10f, 0.28f, -0.20f, 0.20f, 0.85f, 0.96f));
			sim.addJoint(new RagdollJoint(body, lLeg, new Vector3f(ox - 0.25f, dropY + 1.0f, oz), new Vector3f(0.0f, -1.0f, 0.0f),
				-1.20f, 0.40f, -0.28f, 0.10f, -0.20f, 0.20f, 0.85f, 0.96f));
			sim.finalizeRestPose();

			float a = rng.nextFloat() * 6.283f;
			Vector3f dir = new Vector3f((float) Math.cos(a), 0.0f, (float) Math.sin(a));
			sim.applyImpulseAtPoint(new Vector3f(ox, dropY + 1.2f, oz),
				dir.mul((2.5f + rng.nextFloat() * 3.5f) * sim.getTotalMass()), 0.6f);

			boolean touchedGround = false;
			float minRootY = Float.POSITIVE_INFINITY;
			for (int f = 0; f < 220; f++) {
				sim.step(1.0f / 60.0f, tiledFloor);
				RigidBodyPart root = sim.getRootPart();
				if (!touchedGround && root.pos.y < 0.85f && root.vel.y <= 0.5f) {
					touchedGround = true;
					minRootY = root.pos.y;
				}
				if (touchedGround) {
					if (root.pos.y < minRootY) {
						minRootY = root.pos.y;
					} else {
						worstHop = Math.max(worstHop, root.pos.y - minRootY);
					}
					worstUpVy = Math.max(worstUpVy, root.vel.y);
				}
			}
		}
		assertTrue(worstHop < 0.12f, "Heavy high-aspect hip joints must never snap-bounce; worstHop=" + worstHop);
		assertTrue(worstUpVy < 2.2f, "Heavy high-aspect hip joints must never spike upward; worstUpVy=" + worstUpVy);
	}

	@Test
	void tiledBlueIceSlidesSmoothlyAndStairsTumbleWithoutCatapult() {
		PhysicsConfig cfg = PhysicsConfig.fromPreset(PhysicsConfig.Preset.GTA4_EUPHORIA);
		WorldCollider tiledIce = (minX, minY, minZ, maxX, maxY, maxZ, out) -> {
			if (minY >= 0.0 || maxY <= -1.0) {
				return;
			}
			for (int bx = (int) Math.floor(minX); bx <= (int) Math.floor(maxX); bx++) {
				for (int bz = (int) Math.floor(minZ); bz <= (int) Math.floor(maxZ); bz++) {
					out.add(new WorldCollider.ColliderBox(bx, -1.0, bz, bx + 1.0, 0.0, bz + 1.0, 0.98f));
				}
			}
		};
		WorldCollider tiledStone = (minX, minY, minZ, maxX, maxY, maxZ, out) -> {
			if (minY >= 0.0 || maxY <= -1.0) {
				return;
			}
			for (int bx = (int) Math.floor(minX); bx <= (int) Math.floor(maxX); bx++) {
				for (int bz = (int) Math.floor(minZ); bz <= (int) Math.floor(maxZ); bz++) {
					out.add(new WorldCollider.ColliderBox(bx, -1.0, bz, bx + 1.0, 0.0, bz + 1.0, 0.6f));
				}
			}
		};

		RagdollSimulation iceSim = buildHumanoid(cfg, 0.0f);
		RagdollSimulation stoneSim = buildHumanoid(cfg, 0.0f);
		iceSim.applyImpulseAtPoint(new Vector3f(0.0f, 1.1f, 0.0f), new Vector3f(260.0f, 15.0f, 0.0f), 0.8f);
		stoneSim.applyImpulseAtPoint(new Vector3f(0.0f, 1.1f, 0.0f), new Vector3f(260.0f, 15.0f, 0.0f), 0.8f);
		for (int f = 0; f < 220; f++) {
			iceSim.step(1.0f / 60.0f, tiledIce);
			stoneSim.step(1.0f / 60.0f, tiledStone);
		}
		assertTrue(iceSim.getRootPart().pos.x > stoneSim.getRootPart().pos.x + 1.2f,
			"Tiled blue ice must slide smoothly across block seams: ice=" + iceSim.getRootPart().pos.x + ", stone=" + stoneSim.getRootPart().pos.x);

		WorldCollider stairs = (minX, minY, minZ, maxX, maxY, maxZ, out) -> {
			for (int bx = (int) Math.floor(minX); bx <= (int) Math.floor(maxX); bx++) {
				for (int bz = (int) Math.floor(minZ); bz <= (int) Math.floor(maxZ); bz++) {
					if (bz <= 0) {
						out.add(new WorldCollider.ColliderBox(bx, 3.0, bz, bx + 1.0, 4.0, bz + 1.0, 0.6f));
					} else if (bz <= 4) {
						double baseY = 4.0 - bz;
						out.add(new WorldCollider.ColliderBox(bx, baseY, bz, bx + 1.0, baseY + 0.5, bz + 1.0, 0.6f));
						out.add(new WorldCollider.ColliderBox(bx, baseY + 0.5, bz, bx + 1.0, baseY + 1.0, bz + 0.5, 0.6f));
						out.add(new WorldCollider.ColliderBox(bx, baseY - 1.0, bz, bx + 1.0, baseY, bz + 1.0, 0.6f));
					} else {
						out.add(new WorldCollider.ColliderBox(bx, -1.0, bz, bx + 1.0, 0.0, bz + 1.0, 0.6f));
					}
				}
			}
		};
		RagdollSimulation stairSim = buildHumanoid(cfg, 4.0f);
		for (RigidBodyPart p : stairSim.getParts()) {
			p.pos.z += 0.65f;
			p.prevPos.set(p.pos);
		}
		stairSim.applyImpulseAtPoint(new Vector3f(0.0f, 5.2f, 0.65f), new Vector3f(0.0f, 20.0f, 320.0f), 0.55f);
		float maxUpVy = 0.0f;
		for (int f = 0; f < 300; f++) {
			stairSim.step(1.0f / 60.0f, stairs);
			if (f > 10) {
				maxUpVy = Math.max(maxUpVy, stairSim.getRootPart().vel.y);
			}
		}
		assertTrue(stairSim.getRootPart().pos.y < 1.0f,
			"Corpse must tumble all the way down Minecraft stairs to bottom floor, got y=" + stairSim.getRootPart().pos.y);
		assertTrue(maxUpVy < 3.0f,
			"Stairs tumble must not catapult corpse upward, got maxUpVy=" + maxUpVy);
	}

	@Test
	void activeStaggerHoldsBalanceStepsBackAndCollapsesLimp() {
		PhysicsConfig cfg = PhysicsConfig.fromPreset(PhysicsConfig.Preset.GTA4_SOURCE);
		RagdollSimulation sim = buildHumanoid(cfg, 0.0f);
		RigidBodyPart body = sim.getParts().get(0);
		RigidBodyPart rightArm = sim.getParts().get(2);
		RigidBodyPart leftArm = sim.getParts().get(3);
		RigidBodyPart rightLeg = sim.getParts().get(4);
		RigidBodyPart leftLeg = sim.getParts().get(5);
		sim.finalizeRestPose();

		Vector3f impactDir = new Vector3f(0.0f, 0.05f, 1.0f);
		Vector3f woundPos = new Vector3f(-0.18f, 1.25f, -0.08f);
		sim.setInitialVelocity(new Vector3f(0.0f, 0.0f, 1.5f));
		sim.configureEuphoriaReflex(impactDir, 0.62f, false, 42L);
		assertTrue(sim.activateActiveStagger(impactDir, woundPos, 1.25f, 42L));
		sim.applyImpulseAtPoint(woundPos, new Vector3f(0.0f, 0.0f, 1.1f * sim.getTotalMass()), 0.52f, 2.3f);

		WorldCollider floor = flatFloor(0.6f);
		float startZ = body.pos.z;
		float minUpYDuringStagger = 1.0f;
		float maxArmDiff = 0.0f;
		float maxSpread = 0.0f;
		Vector3f bodyUp = new Vector3f();
		Vector3f rArmAxis = new Vector3f();
		Vector3f lArmAxis = new Vector3f();
		Vector3f lLegAxis = new Vector3f();
		Vector3f rLegAxis = new Vector3f();

		for (int f = 0; f < 33; f++) {
			sim.step(1.0f / 60.0f, floor);
			body.rot.transform(new Vector3f(0.0f, 1.0f, 0.0f), bodyUp).normalize();
			minUpYDuringStagger = Math.min(minUpYDuringStagger, bodyUp.y);
			rightArm.rot.transform(new Vector3f(0.0f, -1.0f, 0.0f), rArmAxis).normalize();
			leftArm.rot.transform(new Vector3f(0.0f, -1.0f, 0.0f), lArmAxis).normalize();
			maxArmDiff = Math.max(maxArmDiff, rArmAxis.distance(lArmAxis));
			leftLeg.rot.transform(new Vector3f(0.0f, -1.0f, 0.0f), lLegAxis).normalize();
			rightLeg.rot.transform(new Vector3f(0.0f, -1.0f, 0.0f), rLegAxis).normalize();
			maxSpread = Math.max(maxSpread, (float) Math.acos(Math.max(-1.0f, Math.min(1.0f, lLegAxis.dot(rLegAxis)))));
		}
		assertTrue(sim.isActiveStaggering(),
			"Stagger should still be active at 0.55s (age=" + sim.getAgeSeconds()
				+ ", bodyPos=" + body.pos + ", bodyUpY=" + bodyUp.y
				+ ", minUpY=" + minUpYDuringStagger + ")");
		assertTrue(minUpYDuringStagger > 0.70f, "Torso must fight to stay upright during early stagger; minUpY=" + minUpYDuringStagger);
		assertTrue(body.pos.z > startZ + 0.35f, "Mob must stumble backward away from impact; deltaZ=" + (body.pos.z - startZ));
		assertTrue(maxArmDiff > 0.35f, "Clutch arm and free balance arm must diverge clearly; maxArmDiff=" + maxArmDiff);
		assertTrue(maxSpread <= 0.80f, "Legs must never split while staggering; maxSpread=" + maxSpread);

		for (int f = 0; f < 240; f++) {
			sim.step(1.0f / 60.0f, floor);
		}
		assertFalse(sim.isActiveStaggering(), "Stagger must end cleanly once duration expires");
		assertTrue(Float.isFinite(body.pos.y), "Collapsed corpse position must remain finite");
		assertTrue(body.pos.y < 0.55f, "Mob must collapse flat after active stagger ends; bodyY=" + body.pos.y);
		assertTrue(sim.isSleeping(), "Collapsed corpse must eventually settle asleep: " + describeSleepState("stagger", sim));
	}

	@Test
	void activeStaggerOnRaisedArmZombieClutchesChestWithoutThrowingHandOverhead() {
		PhysicsConfig cfg = PhysicsConfig.fromPreset(PhysicsConfig.Preset.GTA4_EUPHORIA);
		RagdollSimulation sim = new RagdollSimulation(cfg);
		Quaternionf mcBase = new Quaternionf().rotationZ((float) Math.PI);
		Quaternionf raisedArm = new Quaternionf(mcBase).rotateX(-1.5707964f);

		RigidBodyPart body = new RigidBodyPart(0, "body", RigidBodyPart.PartRole.CORE,
			new Vector3f(0.0f, 1.125f, 0.0f), new Quaternionf(mcBase),
			new Vector3f(0.25f, 0.375f, 0.125f), new Vector3f(0.0f, -0.375f, 0.0f), 32.0f);
		RigidBodyPart head = new RigidBodyPart(1, "head", RigidBodyPart.PartRole.HEAD,
			new Vector3f(0.0f, 1.75f, 0.0f), new Quaternionf(mcBase),
			new Vector3f(0.25f, 0.25f, 0.25f), new Vector3f(0.0f, 0.25f, 0.0f), 9.0f);
		Vector3f rSh = new Vector3f(0.3125f, 1.375f, 0.0f);
		Vector3f lSh = new Vector3f(-0.3125f, 1.375f, 0.0f);
		RigidBodyPart rArm = new RigidBodyPart(2, "right_arm", RigidBodyPart.PartRole.ARM,
			raisedArm.transform(new Vector3f(0.0625f, 0.25f, 0.0f), new Vector3f()).add(rSh), new Quaternionf(raisedArm),
			new Vector3f(0.125f, 0.375f, 0.125f), new Vector3f(-0.0625f, -0.25f, 0.0f), 6.5f);
		RigidBodyPart lArm = new RigidBodyPart(3, "left_arm", RigidBodyPart.PartRole.ARM,
			raisedArm.transform(new Vector3f(-0.0625f, 0.25f, 0.0f), new Vector3f()).add(lSh), new Quaternionf(raisedArm),
			new Vector3f(0.125f, 0.375f, 0.125f), new Vector3f(0.0625f, -0.25f, 0.0f), 6.5f);
		RigidBodyPart rLeg = new RigidBodyPart(4, "right_leg", RigidBodyPart.PartRole.LEG,
			new Vector3f(0.119f, 0.375f, 0.0f), new Quaternionf(mcBase),
			new Vector3f(0.125f, 0.375f, 0.125f), new Vector3f(0.0f, -0.375f, 0.0f), 10.5f);
		RigidBodyPart lLeg = new RigidBodyPart(5, "left_leg", RigidBodyPart.PartRole.LEG,
			new Vector3f(-0.119f, 0.375f, 0.0f), new Quaternionf(mcBase),
			new Vector3f(0.125f, 0.375f, 0.125f), new Vector3f(0.0f, -0.375f, 0.0f), 10.5f);
		sim.addPart(body, true); sim.addPart(head, false); sim.addPart(rArm, false);
		sim.addPart(lArm, false); sim.addPart(rLeg, false); sim.addPart(lLeg, false);

		sim.addJoint(new RagdollJoint(body, head, new Vector3f(0.0f, 1.50f, 0.0f), new Vector3f(0.0f, 1.0f, 0.0f), -0.62f, 0.72f, -0.52f, 0.52f, -0.75f, 0.75f, 0.90f, 0.90f));
		sim.addJoint(new RagdollJoint(body, rArm, rSh, new Vector3f(rArm.pos).sub(rSh).normalize(), -2.05f, 0.72f, -0.55f, 1.85f, -0.75f, 0.75f, 0.56f, 0.85f));
		sim.addJoint(new RagdollJoint(body, lArm, lSh, new Vector3f(lArm.pos).sub(lSh).normalize(), -2.05f, 0.72f, -1.85f, 0.55f, -0.75f, 0.75f, 0.56f, 0.85f));
		sim.addJoint(new RagdollJoint(body, rLeg, new Vector3f(0.119f, 0.75f, 0.0f), new Vector3f(0.0f, -1.0f, 0.0f), -1.50f, 0.44f, -0.10f, 0.32f, -0.24f, 0.24f, 0.75f, 0.96f));
		sim.addJoint(new RagdollJoint(body, lLeg, new Vector3f(-0.119f, 0.75f, 0.0f), new Vector3f(0.0f, -1.0f, 0.0f), -1.50f, 0.44f, -0.32f, 0.10f, -0.24f, 0.24f, 0.75f, 0.96f));
		sim.finalizeRestPose();

		Vector3f impactDir = new Vector3f(0.0f, 0.0f, 1.0f);
		Vector3f woundPos = new Vector3f(0.16f, 1.18f, -0.10f);
		assertTrue(sim.activateActiveStagger(impactDir, woundPos, 1.25f, 77L));
		sim.applyImpulseAtPoint(woundPos, new Vector3f(0.0f, 0.0f, 1.2f * sim.getTotalMass()), 0.52f, 2.3f);

		WorldCollider floor = flatFloor(0.6f);
		float maxArmHandYAboveHead = Float.NEGATIVE_INFINITY;
		for (int f = 0; f < 36; f++) {
			sim.step(1.0f / 60.0f, floor);
			Vector3f rHand = rArm.rot.transform(new Vector3f(0.0f, 0.375f, 0.0f)).add(rArm.pos);
			maxArmHandYAboveHead = Math.max(maxArmHandYAboveHead, rHand.y - head.pos.y);
		}
		assertTrue(sim.isActiveStaggering(), "Raised-arm zombie should hold stagger through 0.6s");
		assertTrue(maxArmHandYAboveHead < 0.05f,
			"Raised-arm zombie clutch hand must target chest/gut instead of throwing overhead; maxHandAboveHead=" + maxArmHandYAboveHead);
	}

	@Test
	void activeStaggerAbortsImmediatelyOnCliffDropOrExplosion() {
		PhysicsConfig cfg = PhysicsConfig.fromPreset(PhysicsConfig.Preset.GTA4_SOURCE);

		RagdollSimulation ledgeSim = buildHumanoid(cfg, 0.0f);
		ledgeSim.finalizeRestPose();
		WorldCollider narrowLedge = (minX, minY, minZ, maxX, maxY, maxZ, out) -> {
			if (minY < 0.0 && maxY > -1.0) {
				out.add(new WorldCollider.ColliderBox(-1.0, -1.0, -1.0, 1.0, 0.0, 0.45, 0.6f));
			}
		};
		assertTrue(ledgeSim.activateActiveStagger(
			new Vector3f(0.0f, 0.0f, 1.0f),
			new Vector3f(0.15f, 1.25f, -0.05f),
			1.5f,
			99L
		));
		for (int f = 0; f < 90; f++) {
			ledgeSim.step(1.0f / 60.0f, narrowLedge);
		}
		assertFalse(ledgeSim.isActiveStaggering(), "Stepping off a cliff must immediately cancel active stagger");
		assertTrue(ledgeSim.getRootPart().pos.y < 0.1f, "Mob must fall down off the cliff; y=" + ledgeSim.getRootPart().pos.y);

		RagdollSimulation blastSim = buildHumanoid(cfg, 0.0f);
		blastSim.finalizeRestPose();
		assertTrue(blastSim.activateActiveStagger(
			new Vector3f(0.0f, 0.0f, 1.0f),
			new Vector3f(0.0f, 1.25f, -0.05f),
			1.8f,
			101L
		));
		assertTrue(blastSim.isActiveStaggering());
		blastSim.applyRadialExplosion(new Vector3f(0.0f, 1.0f, -1.0f), 6.0f, 10.0f, 7L);
		assertFalse(blastSim.isActiveStaggering(), "External explosion must immediately cancel active stagger");
	}

	@Test
	void arrowWallPinCarriesDanglesAndDropsImmediatelyWhenWallBlockBroken() {
		PhysicsConfig cfg = PhysicsConfig.fromPreset(PhysicsConfig.Preset.GTA4_SOURCE);
		RagdollSimulation sim = buildHumanoid(cfg, 0.0f);
		RigidBodyPart body = sim.getParts().get(0);
		sim.finalizeRestPose();

		WorldCollider.ColliderBox wallBox = new WorldCollider.ColliderBox(-1.0, 0.0, 1.2, 1.0, 3.0, 2.2, 0.6f);
		java.util.concurrent.atomic.AtomicBoolean wallPresent = new java.util.concurrent.atomic.AtomicBoolean(true);
		WorldCollider roomWithWall = (minX, minY, minZ, maxX, maxY, maxZ, out) -> {
			if (minY < 0.0 && maxY > -1.0) {
				out.add(new WorldCollider.ColliderBox(-20.0, -1.0, -20.0, 20.0, 0.0, 20.0, 0.6f));
			}
			if (wallPresent.get() && maxZ > 1.2 && minZ < 2.2 && maxX > -1.0 && minX < 1.0 && maxY > 0.0 && minY < 3.0) {
				out.add(wallBox);
			}
		};

		Vector3f hitPoint = new Vector3f(0.0f, 1.32f, -0.05f);
		Vector3f wallSurface = new Vector3f(0.0f, 1.48f, 1.20f);
		Vector3f wallNormal = new Vector3f(0.0f, 0.0f, -1.0f);
		Vector3f worldPinPos = new Vector3f(wallSurface).fma(0.12f, wallNormal);
		Vector3f arrowDir = new Vector3f(0.0f, 0.06f, 1.0f).normalize();

		assertTrue(sim.armWallPin(body, hitPoint, worldPinPos, wallSurface, wallNormal, arrowDir, wallBox));
		boolean sawLockEvent = false;
		for (int f = 0; f < 180; f++) {
			sim.step(1.0f / 60.0f, roomWithWall);
			if (sim.consumeWallPinLockEvent(null, null)) {
				sawLockEvent = true;
			}
		}

		assertTrue(sawLockEvent, "Flight-to-pin should carry torso to the wall and fire lock event");
		assertTrue(sim.isWallPinLocked(), "Corpse must remain locked to the wall while wall block exists");
		assertTrue(body.pos.y > 0.95f, "Wall-pinned corpse must hang elevated on the wall; bodyY=" + body.pos.y);
		assertTrue(Math.abs(body.pos.z - worldPinPos.z) < 0.25f, "Pinned torso must stay snugly against wall face; z=" + body.pos.z);

		assertFalse(sim.damageWallPinAndCheckReleased(), "First strike should rattle pinned corpse without detaching yet");
		assertTrue(sim.isWallPinLocked());

		wallPresent.set(false);
		sim.step(1.0f / 60.0f, roomWithWall);
		assertFalse(sim.isPinnedToWall(), "Mining the wall block must immediately release wall pin");
		assertFalse(sim.isSleeping(), "Unpinned corpse must wake immediately");

		for (int f = 0; f < 180; f++) {
			sim.step(1.0f / 60.0f, roomWithWall);
		}
		assertTrue(body.pos.y < 0.50f, "Released corpse must fall cleanly onto the floor; bodyY=" + body.pos.y);
	}

	@Test
	void spiderDeathCurlFlipsBellyUpAndCurlsAllLegsInward() {
		PhysicsConfig cfg = PhysicsConfig.fromPreset(PhysicsConfig.Preset.GTA4_SOURCE);
		RagdollSimulation sim = new RagdollSimulation(cfg);

		RigidBodyPart body0 = new RigidBodyPart(
			0, "body0", RigidBodyPart.PartRole.CORE,
			new Vector3f(0.0f, 0.48f, 0.0f), new Quaternionf(),
			new Vector3f(0.22f, 0.18f, 0.22f), new Vector3f(), 22.0f
		);
		RigidBodyPart head = new RigidBodyPart(
			1, "head", RigidBodyPart.PartRole.HEAD,
			new Vector3f(0.0f, 0.48f, 0.42f), new Quaternionf(),
			new Vector3f(0.24f, 0.22f, 0.24f), new Vector3f(0.0f, 0.0f, -0.20f), 14.0f
		);
		RigidBodyPart body1 = new RigidBodyPart(
			2, "body1", RigidBodyPart.PartRole.APPENDAGE,
			new Vector3f(0.0f, 0.50f, -0.48f), new Quaternionf(),
			new Vector3f(0.32f, 0.24f, 0.36f), new Vector3f(0.0f, 0.0f, 0.32f), 18.0f
		);
		sim.addPart(body0, true);
		sim.addPart(head, false);
		sim.addPart(body1, false);
		sim.addJoint(new RagdollJoint(body0, head, new Vector3f(0.0f, 0.48f, 0.22f), new Vector3f(0.0f, 0.0f, 1.0f),
			-0.55f, 0.55f, -0.50f, 0.50f, -0.45f, 0.45f, 0.90f, 0.90f));
		sim.addJoint(new RagdollJoint(body0, body1, new Vector3f(0.0f, 0.50f, -0.16f), new Vector3f(0.0f, 0.0f, -1.0f),
			-0.38f, 0.45f, -0.38f, 0.38f, -0.25f, 0.25f, 1.35f, 1.12f));

		float[] zOffsets = {-0.14f, -0.04f, 0.06f, 0.16f};
		String[] legNames = {"hind", "middle_hind", "middle_front", "front"};
		int idx = 3;
		for (int side = -1; side <= 1; side += 2) {
			for (int k = 0; k < 4; k++) {
				Vector3f hip = new Vector3f(side * 0.22f, 0.45f, zOffsets[k]);
				// Splayed outward and slightly downward in standing stance
				Vector3f legDir = new Vector3f(side * 0.85f, -0.52f, (k - 1.5f) * 0.14f).normalize();
				float legLen = 0.72f;
				Vector3f com = new Vector3f(hip).fma(legLen * 0.5f, legDir);
				Quaternionf rot = new Quaternionf().rotationTo(new Vector3f(0.0f, -1.0f, 0.0f), legDir);
				Vector3f pivotLocal = rot.transformInverse(new Vector3f(hip).sub(com));
				RigidBodyPart leg = new RigidBodyPart(
					idx++, (side < 0 ? "right_" : "left_") + legNames[k] + "_leg",
					RigidBodyPart.PartRole.LEG, com, rot,
					new Vector3f(0.06f, legLen * 0.5f, 0.06f), pivotLocal, 4.0f
				);
				sim.addPart(leg, false);
				sim.addJoint(new RagdollJoint(
					body0, leg, hip, legDir,
					-1.35f, 1.35f, -1.25f, 1.25f, -0.45f, 0.45f, 0.78f, 1.15f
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

		float initialBellyDot = averageSpiderLegBellyAlignment(sim, new Vector3f(0.0f, -1.0f, 0.0f));
		assertTrue(sim.activateSpiderDeathCurl(new Vector3f(1.0f, 0.1f, 0.2f), false, 42L));

		WorldCollider floor = flatFloor(0.6f);
		for (int f = 0; f < 160; f++) {
			sim.step(1.0f / 60.0f, floor);
		}

		Vector3f bodyUpWorld = body0.rot.transform(new Vector3f(0.0f, 1.0f, 0.0f)).normalize();
		Vector3f bellyWorld = new Vector3f(bodyUpWorld).negate();
		float finalBellyDot = averageSpiderLegBellyAlignment(sim, bellyWorld);

		// Also measure lateral tip spread perpendicular to spider's spine & belly so straight legs stay an open
		// fanned V-cradle instead of collapsing past 90 deg into a weird vertical chimney!
		Vector3f spineW = new Vector3f(head.pos).sub(body0.pos);
		spineW.fma(-spineW.dot(bellyWorld), bellyWorld).normalize();
		Vector3f latW = new Vector3f(bellyWorld).cross(spineW).normalize();
		float tipSpreadSum = 0.0f;
		int legN = 0;
		for (RigidBodyPart p : sim.getParts()) {
			if (p.role == RigidBodyPart.PartRole.LEG) {
				Vector3f pivot = p.getPivotWorldPos(new Vector3f());
				Vector3f tip = new Vector3f(p.pos).mul(2.0f).sub(pivot);
				tipSpreadSum += Math.abs(tip.sub(body0.pos).dot(latW));
				legN++;
			}
		}
		float avgLateralTipSpread = tipSpreadSum / Math.max(1, legN);

		assertTrue(bodyUpWorld.y < -0.40f, "Dead spider should flip belly-up onto its back; bodyUp.y=" + bodyUpWorld.y);
		assertTrue(finalBellyDot > initialBellyDot + 0.16f,
			"Spider legs should curl clearly upward toward belly (initial=" + initialBellyDot + ", final=" + finalBellyDot + ")");
		assertTrue(finalBellyDot < 0.94f && avgLateralTipSpread > 0.30f,
			"Straight spider legs must stay an open fanned V-cradle rather than a vertical chimney (finalBellyDot="
				+ finalBellyDot + ", avgLateralTipSpread=" + avgLateralTipSpread + ")");
		assertTrue(Float.isFinite(body0.pos.y) && body0.pos.y >= 0.05f && body0.pos.y < 0.75f,
			"Curled spider must rest stably on the floor; y=" + body0.pos.y);
	}

	private static float averageSpiderLegBellyAlignment(RagdollSimulation sim, Vector3f bellyWorld) {
		float sum = 0.0f;
		int count = 0;
		for (RigidBodyPart p : sim.getParts()) {
			if (p.role == RigidBodyPart.PartRole.LEG) {
				Vector3f dir = new Vector3f(p.pos).sub(p.getPivotWorldPos(new Vector3f())).normalize();
				sum += dir.dot(bellyWorld);
				count++;
			}
		}
		return count > 0 ? sum / count : 0.0f;
	}

	@Test
	void trueSkeletonCollapseSeversJointsScattersBonesAndWakesOnPartialMining() {
		PhysicsConfig cfg = PhysicsConfig.fromPreset(PhysicsConfig.Preset.GTA4_SOURCE);
		RagdollSimulation sim = buildHumanoid(cfg, 0.0f);
		sim.finalizeRestPose();

		assertTrue(sim.collapseSkeletonJoints(new Vector3f(0.8f, 0.1f, 0.6f), 2027L));
		assertTrue(sim.isCollapsedSkeleton());
		assertTrue(sim.getJoints().isEmpty(), "Collapsed skeleton must sever all articulated joints");

		Vector3f[] visualPivots = JointSeamResolver.computeVisualPivots(sim);
		for (int i = 0; i < sim.getParts().size(); i++) {
			Vector3f physPivot = sim.getParts().get(i).getPivotWorldPos(new Vector3f());
			assertEquals(0.0f, visualPivots[i].distance(physPivot), 1e-4f,
				"Collapsed skeleton visual pivots must track each bone's independent physical pivot");
		}

		java.util.concurrent.atomic.AtomicBoolean floorIntact = new java.util.concurrent.atomic.AtomicBoolean(true);
		WorldCollider floor = (minX, minY, minZ, maxX, maxY, maxZ, out) -> {
			if (floorIntact.get() && minY < 0.0 && maxY > -1.0) {
				out.add(new WorldCollider.ColliderBox(-20.0, -1.0, -20.0, 20.0, 0.0, 20.0, 0.6f));
			}
		};

		List<RagdollSimulation.BoneImpactEvent> allBoneEvents = new java.util.ArrayList<>();
		java.util.Set<Integer> noisyBones = new java.util.HashSet<>();
		for (int f = 0; f < 220; f++) {
			sim.step(1.0f / 60.0f, floor);
			List<RagdollSimulation.BoneImpactEvent> frameEv = new java.util.ArrayList<>();
			sim.drainBoneImpactEvents(frameEv);
			for (RagdollSimulation.BoneImpactEvent ev : frameEv) {
				allBoneEvents.add(ev);
				noisyBones.add(ev.partIndex());
			}
		}

		assertTrue(allBoneEvents.size() >= 4 && noisyBones.size() >= 3,
			"Collapsed skeleton bones should emit cascading multi-bone landing clatter events (events="
				+ allBoneEvents.size() + ", uniqueBones=" + noisyBones.size() + ")");

		RigidBodyPart torso = sim.getParts().get(0);
		float maxSpread = 0.0f;
		for (RigidBodyPart p : sim.getParts()) {
			assertTrue(Float.isFinite(p.pos.x) && Float.isFinite(p.pos.y) && Float.isFinite(p.pos.z));
			assertTrue(p.pos.y >= -0.02f && p.pos.y < 0.65f, "Bone " + p.name + " should settle on ground; y=" + p.pos.y);
			maxSpread = Math.max(maxSpread, p.pos.distance(torso.pos));
		}
		assertTrue(maxSpread > 0.35f && maxSpread < 6.5f,
			"Collapsed skeleton bones should scatter naturally without exploding; maxSpread=" + maxSpread);
		assertEquals(sim.getParts().get(1).mass, sim.computeConnectedComponentMass(sim.getParts().get(1)), 1e-4f,
			"Grabbing a detached skull must only carry the skull's own light mass");

		// Strict single-bone melee isolation: hitting ONLY the skull must impart zero impulse to all other bones
		for (RigidBodyPart p : sim.getParts()) {
			p.vel.zero();
			p.angVel.zero();
		}
		RigidBodyPart skull = sim.getParts().get(1);
		sim.applyImpulseToPart(skull, new Vector3f(skull.pos), new Vector3f(0.0f, 1.5f, 5.0f).mul(skull.mass), 8.5f);
		assertTrue(skull.vel.length() > 3.5f, "Struck bone must launch cleanly; v=" + skull.vel.length());
		for (RigidBodyPart p : sim.getParts()) {
			if (p != skull) {
				assertEquals(0.0f, p.vel.length(), 1e-6f,
					"Hitting a single bone must NOT telekinetically move sibling bone " + p.name);
			}
		}

		floorIntact.set(false);
		sim.step(1.0f / 60.0f, floor);
		assertFalse(sim.isSleeping(), "Removing floor beneath collapsed bones must wake them immediately");
	}

	@Test
	void heavyCorpseGrabDragsHumanoidWithWeightCannotLevitateGolemAndLiftsDetachedSkull() {
		PhysicsConfig cfg = PhysicsConfig.fromPreset(PhysicsConfig.Preset.GTA4_SOURCE);
		WorldCollider floor = flatFloor(0.6f);

		// 1. Intact humanoid (~105kg): dragging by hand pulls body across ground while keeping torso heavy & grounded
		RagdollSimulation human = buildHumanoid(cfg, 0.0f);
		human.finalizeRestPose();
		for (int f = 0; f < 100; f++) {
			human.step(1.0f / 60.0f, floor);
		}
		RigidBodyPart torso = human.getParts().get(0);
		RigidBodyPart leftArm = human.getParts().get(2);
		float startZ = torso.pos.z;
		assertTrue(human.startGrab(leftArm, new Vector3f(leftArm.pos), 1.0f, 1.0f));
		for (int f = 0; f < 120; f++) {
			human.updateGrabTarget(new Vector3f(0.0f, 1.65f, startZ + 2.4f), 1.0f);
			human.step(1.0f / 60.0f, floor);
		}
		assertFalse(human.isSleeping(), "Dragged corpse must never fall asleep mid-drag");
		assertTrue(torso.pos.z > startZ + 0.55f, "Humanoid corpse should drag smoothly across the floor; dz=" + (torso.pos.z - startZ));
		assertTrue(torso.pos.y < 1.25f, "Heavy humanoid torso must stay grounded/heavy instead of levitating high; y=" + torso.pos.y);

		// 2. Massive Iron Golem (~700kg): cannot be lifted into the air
		RagdollSimulation golem = new RagdollSimulation(cfg);
		RigidBodyPart gBody = new RigidBodyPart(
			0, "body", RigidBodyPart.PartRole.CORE,
			new Vector3f(0.0f, 0.50f, 0.0f), new Quaternionf(),
			new Vector3f(0.55f, 0.50f, 0.35f), new Vector3f(), 700.0f
		);
		golem.addPart(gBody, true);
		golem.finalizeRestPose();
		assertTrue(golem.startGrab(gBody, new Vector3f(gBody.pos), 1.25f, 1.0f));
		for (int f = 0; f < 90; f++) {
			golem.updateGrabTarget(new Vector3f(0.0f, 2.8f, 2.0f), 1.0f);
			golem.step(1.0f / 60.0f, floor);
		}
		assertTrue(gBody.pos.y < 0.70f, "700kg Iron Golem must resist lifting off the ground; y=" + gBody.pos.y);

		// 3. Detached skeleton skull (~18kg): light enough to lift cleanly into the air and heave forward
		RagdollSimulation skel = buildHumanoid(cfg, 0.0f);
		skel.finalizeRestPose();
		skel.collapseSkeletonJoints(new Vector3f(0.0f, 0.0f, 1.0f), 99L);
		for (int f = 0; f < 90; f++) {
			skel.step(1.0f / 60.0f, floor);
		}
		RigidBodyPart skull = skel.getParts().get(1);
		float skullRestY = skull.pos.y;
		assertTrue(skel.startGrab(skull, new Vector3f(skull.pos), 1.0f, 1.0f));
		for (int f = 0; f < 75; f++) {
			skel.updateGrabTarget(new Vector3f(skull.pos.x, 1.65f, skull.pos.z + 0.5f), 1.0f);
			skel.step(1.0f / 60.0f, floor);
		}
		assertTrue(skull.pos.y > skullRestY + 0.65f,
			"Light detached skull should lift cleanly off the ground (rest=" + skullRestY + ", lifted=" + skull.pos.y + ")");
		assertTrue(skel.heaveAndReleaseGrab(new Vector3f(0.0f, 0.1f, 1.0f), 1.0f));
		assertFalse(skel.isGrabbed());
		assertTrue(skull.vel.z > 3.0f, "Heaving light skull should throw it forward; vz=" + skull.vel.z);
	}

	@Test
	void pigSideCollapseTopplesVanillaPigOntoFlankInsteadOfStandingDead() {
		PhysicsConfig cfg = PhysicsConfig.fromPreset(PhysicsConfig.Preset.GTA4_SOURCE);
		WorldCollider floor = flatFloor(0.6f);

		Vector3f[] attackDirs = {
			new Vector3f(0.0f, -0.14f, -0.99f).normalize(), // frontal downward sword strike
			new Vector3f(0.0f, 0.0f, 1.0f),                 // rear strike
			new Vector3f(1.0f, -0.08f, 0.1f).normalize(),   // side strike
			new Vector3f(0.0f, 0.0f, 0.0f)                  // zero knockback (poison/slump)
		};

		for (int c = 0; c < attackDirs.length; c++) {
			RagdollSimulation pig = new RagdollSimulation(cfg);
			// Exact vanilla Minecraft PigModel geometry: body is 10x16x8 rotated 90 deg around X,
			// supported by 4 short stubby 4x6x4 legs (wide low center of gravity).
			Quaternionf bodySpawnRot = new Quaternionf().rotateX((float) (Math.PI * 0.5));
			RigidBodyPart body = new RigidBodyPart(
				0, "body", RigidBodyPart.PartRole.CORE,
				new Vector3f(0.0f, 0.625f, 0.0f), bodySpawnRot,
				new Vector3f(0.3125f, 0.50f, 0.25f), new Vector3f(), 38.0f
			);
			RigidBodyPart head = new RigidBodyPart(
				1, "head", RigidBodyPart.PartRole.HEAD,
				new Vector3f(0.0f, 0.68f, 0.62f), new Quaternionf(),
				new Vector3f(0.25f, 0.25f, 0.25f), new Vector3f(0.0f, 0.0f, -0.22f), 14.0f
			);
			pig.addPart(body, true);
			pig.addPart(head, false);
			pig.addJoint(new RagdollJoint(body, head, new Vector3f(0.0f, 0.68f, 0.42f), new Vector3f(0.0f, 0.0f, 1.0f),
				-0.62f, 0.72f, -0.52f, 0.52f, -0.75f, 0.75f, 0.90f, 0.90f));

			float[][] legHips = {
				{-0.1875f, 0.375f, 0.4375f}, {0.1875f, 0.375f, 0.4375f},
				{-0.1875f, 0.375f, -0.4375f}, {0.1875f, 0.375f, -0.4375f}
			};
			String[] names = {"right_front_leg", "left_front_leg", "right_hind_leg", "left_hind_leg"};
			for (int i = 0; i < 4; i++) {
				Vector3f hip = new Vector3f(legHips[i][0], legHips[i][1], legHips[i][2]);
				RigidBodyPart leg = new RigidBodyPart(
					2 + i, names[i], RigidBodyPart.PartRole.LEG,
					new Vector3f(hip.x, 0.1875f, hip.z), new Quaternionf(),
					new Vector3f(0.125f, 0.1875f, 0.125f), new Vector3f(0.0f, 0.1875f, 0.0f), 6.5f
				);
				pig.addPart(leg, false);
				pig.addJoint(new RagdollJoint(body, leg, hip, new Vector3f(0.0f, -1.0f, 0.0f),
					-1.35f, 1.25f, -1.15f, 1.15f, -0.40f, 0.40f, 0.45f, 0.85f));
			}
			pig.finalizeRestPose();

			// Record pig's true dorsal up vector in rotated body local space (since PigModel body has xRot = PI/2)
			Vector3f pigUpLocal = body.rot.transformInverse(new Vector3f(0.0f, 1.0f, 0.0f), new Vector3f()).normalize();

			Vector3f dir = attackDirs[c];
			pig.configureEuphoriaReflex(dir, 0.65f, false, 170L + c);
			if (dir.lengthSquared() > 1e-4f) {
				pig.applyImpulseAtPoint(new Vector3f(0.0f, 0.72f, 0.40f), new Vector3f(dir).mul(2.8f * pig.getTotalMass()), 0.55f);
			}
			pig.applyPigSideCollapse(dir, 170L + c);

			for (int f = 0; f < 180; f++) {
				pig.step(1.0f / 60.0f, floor);
			}

			Vector3f pigUpWorld = body.rot.transform(pigUpLocal, new Vector3f()).normalize();
			assertTrue(Math.abs(pigUpWorld.y) < 0.45f,
				"Vanilla Pig case " + c + " must topple onto its flank instead of standing on 4 legs; pigUp.y=" + pigUpWorld.y);
			assertTrue(body.pos.y < 0.52f, "Toppled pig torso case " + c + " should rest on ground; body.y=" + body.pos.y);
		}
	}

	@Test
	void pullingWallPinnedCorpseRipsItFreeCleanly() {
		PhysicsConfig cfg = PhysicsConfig.fromPreset(PhysicsConfig.Preset.GTA4_SOURCE);
		RagdollSimulation sim = buildHumanoid(cfg, 0.0f);
		RigidBodyPart body = sim.getParts().get(0);
		sim.finalizeRestPose();

		WorldCollider.ColliderBox wallBox = new WorldCollider.ColliderBox(-1.0, 0.0, 1.2, 1.0, 3.0, 2.2, 0.6f);
		WorldCollider roomWithWall = (minX, minY, minZ, maxX, maxY, maxZ, out) -> {
			if (minY < 0.0 && maxY > -1.0) {
				out.add(new WorldCollider.ColliderBox(-20.0, -1.0, -20.0, 20.0, 0.0, 20.0, 0.6f));
			}
			if (maxZ > 1.2 && minZ < 2.2 && maxX > -1.0 && minX < 1.0 && maxY > 0.0 && minY < 3.0) {
				out.add(wallBox);
			}
		};

		Vector3f wallSurface = new Vector3f(0.0f, 1.48f, 1.20f);
		Vector3f wallNormal = new Vector3f(0.0f, 0.0f, -1.0f);
		Vector3f worldPinPos = new Vector3f(wallSurface).fma(0.12f, wallNormal);
		assertTrue(sim.armWallPin(body, new Vector3f(body.pos), worldPinPos, wallSurface, wallNormal, new Vector3f(0.0f, 0.0f, 1.0f), wallBox));
		for (int f = 0; f < 90; f++) {
			sim.step(1.0f / 60.0f, roomWithWall);
		}
		assertTrue(sim.isWallPinLocked());

		assertTrue(sim.startGrab(body, new Vector3f(body.pos), 1.0f, 1.0f));
		for (int f = 0; f < 45; f++) {
			sim.updateGrabTarget(new Vector3f(0.0f, 1.2f, -1.0f), 1.0f);
			sim.step(1.0f / 60.0f, roomWithWall);
		}
		assertFalse(sim.isPinnedToWall(), "Pulling firmly on a wall-pinned corpse with grab key should rip it free from the wall");
	}

	@Test
	void lavaEntryTriggersSparksIgnitesCorpseSinksSlowlyAndExtinguishesInWater() {
		PhysicsConfig cfg = PhysicsConfig.fromPreset(PhysicsConfig.Preset.GTA4_SOURCE);
		RagdollSimulation sim = buildHumanoid(cfg, 2.6f);
		sim.finalizeRestPose();

		// Lava pool from y = -1.0 to y = 2.0 above an obsidian floor at y = -1.0
		WorldCollider lavaPool = new WorldCollider() {
			@Override
			public void collectBlockColliders(double minX, double minY, double minZ, double maxX, double maxY, double maxZ, List<ColliderBox> out) {
				if (minY < -1.0 && maxY > -2.0) {
					out.add(new ColliderBox(-20.0, -2.0, -20.0, 20.0, -1.0, 20.0, 0.6f));
				}
			}

			@Override
			public FluidSample sampleFluid(double x, double y, double z, float halfHeight) {
				double top = 2.0;
				double bot = y - halfHeight;
				if (bot >= top) {
					return FluidSample.DRY;
				}
				float sub = (float) Math.max(0.0, Math.min(1.0, (top - bot) / Math.max(2.0f * halfHeight, 0.2f)));
				return new FluidSample(sub, 0.0f, 0.0f, 0.0f, true);
			}
		};

		float peakLavaSplash = 0.0f;
		Vector3f splashPos = new Vector3f();
		for (int f = 0; f < 60; f++) {
			sim.step(1.0f / 60.0f, lavaPool);
			peakLavaSplash = Math.max(peakLavaSplash, sim.consumeLavaSplash(splashPos));
		}

		RigidBodyPart torso = sim.getParts().get(0);
		float yAfter1s = torso.pos.y;
		assertTrue(peakLavaSplash > 1.5f, "Dropping into lava should emit a spark splash; peak=" + peakLavaSplash);
		assertTrue(sim.isInLava() && sim.isOnFire(), "Corpse in lava must ignite and track lava submersion");
		assertTrue(torso.vel.y < 0.0f && torso.vel.y > -2.2f,
			"Corpse should sink slowly and viscously in lava instead of floating or free-falling; vy=" + torso.vel.y);

		for (int f = 0; f < 220; f++) {
			sim.step(1.0f / 60.0f, lavaPool);
		}
		assertTrue(torso.pos.y < yAfter1s - 0.55f,
			"Corpse must continue sinking steadily into deep lava (y1s=" + yAfter1s + ", yFinal=" + torso.pos.y + ")");

		// Dropping burning corpse into water extinguishes fire immediately
		WorldCollider waterPool = new WorldCollider() {
			@Override
			public void collectBlockColliders(double minX, double minY, double minZ, double maxX, double maxY, double maxZ, List<ColliderBox> out) {
				if (minY < -4.0 && maxY > -5.0) {
					out.add(new ColliderBox(-20.0, -5.0, -20.0, 20.0, -4.0, 20.0, 0.6f));
				}
			}

			@Override
			public FluidSample sampleFluid(double x, double y, double z, float halfHeight) {
				return new FluidSample(0.85f, 0.0f, 0.0f, 0.0f, false);
			}
		};
		boolean extinguished = false;
		for (int f = 0; f < 10; f++) {
			sim.step(1.0f / 60.0f, waterPool);
			if (sim.consumeWaterExtinguishEvent()) {
				extinguished = true;
			}
		}
		assertTrue(extinguished, "Entering water must trigger extinguish steam event on burning corpse");
		assertFalse(sim.isOnFire(), "Burning corpse must extinguish immediately upon entering water");
	}

	@Test
	void woundSurfaceProjectorClampsFlushInsideThinLimbFaceWithRightHandedNormal() {
		// Thin 4px Minecraft arm: 0.25m wide x 0.75m tall x 0.25m deep
		Vector3f armHalf = new Vector3f(0.125f, 0.375f, 0.125f);
		Vector3f[] hitPoints = {
			new Vector3f(0.11f, 0.35f, 0.12f),  // extreme top corner edge
			new Vector3f(-0.12f, -0.34f, 0.02f), // bottom-left edge
			new Vector3f(0.0f, 0.0f, -0.12f)    // back face center
		};
		Vector3f[] inwardDirs = {
			new Vector3f(-0.1f, 0.0f, -1.0f),
			new Vector3f(1.0f, 0.0f, 0.0f),
			new Vector3f(0.0f, 0.0f, 1.0f)
		};

		Vector3f c0 = new Vector3f(), c1 = new Vector3f(), c2 = new Vector3f(), c3 = new Vector3f();
		Vector3f e1 = new Vector3f(), e2 = new Vector3f(), cross = new Vector3f();
		for (int i = 0; i < hitPoints.length; i++) {
			WoundSurfaceProjector.ProjectedQuad q = WoundSurfaceProjector.projectOntoSymmetricBox(
				armHalf, hitPoints[i], inwardDirs[i], 0.16f, 0.16f, 0.0045f, i * 3 + 1
			);
			q.writeCorners(c0, c1, c2, c3);

			// Verify outward CCW winding matches normalLocal
			e1.set(c1).sub(c0);
			e2.set(c3).sub(c0);
			e1.cross(e2, cross).normalize();
			assertTrue(cross.dot(q.normalLocal()) > 0.999f,
				"Wound quad winding must face strictly outward along normalLocal; dot=" + cross.dot(q.normalLocal()));

			// Verify every corner sits flush outside the chosen face and strictly within the limb's tangent bounds
			Vector3f[] corners = {c0, c1, c2, c3};
			for (Vector3f c : corners) {
				if (Math.abs(q.normalLocal().x) > 0.5f) {
					assertEquals(Math.signum(q.normalLocal().x) * (armHalf.x + 0.0045f), c.x, 1e-4f);
					assertTrue(Math.abs(c.y) <= armHalf.y + 1e-4f && Math.abs(c.z) <= armHalf.z + 1e-4f,
						"Corner overhung X-face of thin arm: " + c);
				} else if (Math.abs(q.normalLocal().y) > 0.5f) {
					assertEquals(Math.signum(q.normalLocal().y) * (armHalf.y + 0.0045f), c.y, 1e-4f);
					assertTrue(Math.abs(c.x) <= armHalf.x + 1e-4f && Math.abs(c.z) <= armHalf.z + 1e-4f,
						"Corner overhung Y-face of thin arm: " + c);
				} else {
					assertEquals(Math.signum(q.normalLocal().z) * (armHalf.z + 0.0045f), c.z, 1e-4f);
					assertTrue(Math.abs(c.x) <= armHalf.x + 1e-4f && Math.abs(c.y) <= armHalf.y + 1e-4f,
						"Corner overhung Z-face of thin arm: " + c);
				}
			}
		}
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
