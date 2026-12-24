package com.kineticragdoll.client.physics;

import com.kineticragdoll.physics.WorldCollider;
import java.util.List;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BubbleColumnBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class MinecraftWorldCollider implements WorldCollider {
	private final ClientLevel level;
	private final BlockPos.MutableBlockPos mutablePos = new BlockPos.MutableBlockPos();

	public MinecraftWorldCollider(ClientLevel level) {
		this.level = level;
	}

	@Override
	public void collectBlockColliders(
		double minX,
		double minY,
		double minZ,
		double maxX,
		double maxY,
		double maxZ,
		List<ColliderBox> out
	) {
		if (!Double.isFinite(minX) || !Double.isFinite(minY) || !Double.isFinite(minZ)
			|| !Double.isFinite(maxX) || !Double.isFinite(maxY) || !Double.isFinite(maxZ)) {
			return;
		}
		int x0 = Mth.floor(minX);
		int y0 = Mth.floor(minY);
		int z0 = Mth.floor(minZ);
		int x1 = Mth.floor(maxX);
		int y1 = Mth.floor(maxY);
		int z1 = Mth.floor(maxZ);
		if ((x1 - x0) > 48 || (y1 - y0) > 48 || (z1 - z0) > 48) {
			int cx = (x0 + x1) >> 1;
			int cy = (y0 + y1) >> 1;
			int cz = (z0 + z1) >> 1;
			x0 = Math.max(x0, cx - 16);
			x1 = Math.min(x1, cx + 16);
			y0 = Math.max(y0, cy - 16);
			y1 = Math.min(y1, cy + 16);
			z0 = Math.max(z0, cz - 16);
			z1 = Math.min(z1, cz + 16);
		}

		for (int bx = x0; bx <= x1; bx++) {
			for (int bz = z0; bz <= z1; bz++) {
				for (int by = y0; by <= y1; by++) {
					this.mutablePos.set(bx, by, bz);
					BlockState state = this.level.getBlockState(this.mutablePos);
					if (state.isAir()) {
						continue;
					}
					VoxelShape shape = state.getCollisionShape(this.level, this.mutablePos);
					if (shape.isEmpty()) {
						continue;
					}
					float friction = state.getBlock().getFriction();
					final int fbx = bx;
					final int fby = by;
					final int fbz = bz;
					shape.forAllBoxes((sx0, sy0, sz0, sx1, sy1, sz1) -> out.add(new ColliderBox(
						fbx + sx0, fby + sy0, fbz + sz0,
						fbx + sx1, fby + sy1, fbz + sz1,
						friction
					)));
				}
			}
		}
	}

	@Override
	public FluidSample sampleFluid(double x, double y, double z) {
		return sampleFluid(x, y, z, 0.25f);
	}

	@Override
	public FluidSample sampleFluid(double x, double y, double z, float halfHeight) {
		int bx = Mth.floor(x);
		int by = Mth.floor(y);
		int bz = Mth.floor(z);
		float span = Math.max(0.14f, halfHeight);

		this.mutablePos.set(bx, by, bz);
		FluidState fluid = this.level.getFluidState(this.mutablePos);
		int sampleY = by;

		if (fluid.isEmpty()) {
			// Limb center might hover just above water surface while lower half is submerged
			this.mutablePos.set(bx, by - 1, bz);
			FluidState below = this.level.getFluidState(this.mutablePos);
			if (below.isEmpty()) {
				return FluidSample.DRY;
			}
			fluid = below;
			sampleY = by - 1;
		} else {
			// Walk upward along connected water column (up to 4 blocks) to find the true surface height
			for (int dy = 1; dy <= 4; dy++) {
				this.mutablePos.set(bx, by + dy, bz);
				FluidState above = this.level.getFluidState(this.mutablePos);
				if (above.isEmpty()) {
					break;
				}
				fluid = above;
				sampleY = by + dy;
			}
		}

		this.mutablePos.set(bx, sampleY, bz);
		float surfaceY = sampleY + fluid.getHeight(this.level, this.mutablePos);
		double bottomY = y - span;
		if (bottomY >= surfaceY) {
			return FluidSample.DRY;
		}

		float sub = Mth.clamp((float) ((surfaceY - bottomY) / (2.0 * span)), 0.0f, 1.0f);
		this.mutablePos.set(bx, by, bz);
		FluidState flowFluid = this.level.getFluidState(this.mutablePos);
		if (flowFluid.isEmpty()) {
			flowFluid = fluid;
			this.mutablePos.set(bx, sampleY, bz);
		}
		Vec3 flow = flowFluid.getFlow(this.level, this.mutablePos);
		float flowY = (float) flow.y;
		BlockState bs = this.level.getBlockState(this.mutablePos);
		if (bs.is(Blocks.BUBBLE_COLUMN)) {
			flowY += bs.getValue(BubbleColumnBlock.DRAG_DOWN) ? -0.45f : 0.60f;
		}
		return new FluidSample(sub, (float) flow.x, flowY, (float) flow.z, fluid.is(FluidTags.LAVA));
	}
}
