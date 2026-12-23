package com.kineticragdoll.client.physics;

import com.kineticragdoll.physics.WorldCollider;
import java.util.List;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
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
		int x0 = Mth.floor(minX);
		int y0 = Mth.floor(minY);
		int z0 = Mth.floor(minZ);
		int x1 = Mth.floor(maxX);
		int y1 = Mth.floor(maxY);
		int z1 = Mth.floor(maxZ);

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
		int bx = Mth.floor(x);
		int by = Mth.floor(y);
		int bz = Mth.floor(z);
		this.mutablePos.set(bx, by, bz);
		FluidState fluid = this.level.getFluidState(this.mutablePos);
		if (fluid.isEmpty()) {
			return FluidSample.DRY;
		}
		float surfaceY = by + fluid.getHeight(this.level, this.mutablePos);
		if (y > surfaceY + 0.12) {
			return FluidSample.DRY;
		}
		float sub = Mth.clamp((surfaceY - (float) y + 0.25f) / 0.45f, 0.0f, 1.0f);
		Vec3 flow = fluid.getFlow(this.level, this.mutablePos);
		return new FluidSample(sub, (float) flow.x, (float) flow.y, (float) flow.z, fluid.is(FluidTags.LAVA));
	}
}
