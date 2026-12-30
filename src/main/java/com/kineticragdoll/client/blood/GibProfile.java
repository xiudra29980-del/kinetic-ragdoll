package com.kineticragdoll.client.blood;

import com.kineticragdoll.client.ragdoll.RigidItemProp;
//? if >=1.21 {
import net.minecraft.tags.EntityTypeTags;
//?} else {
/*import net.minecraft.world.entity.MobType;
*///?}
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Animal;
//? if >=1.21.11 {
import net.minecraft.world.entity.animal.chicken.Chicken;
import net.minecraft.world.entity.animal.cow.AbstractCow;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.animal.sheep.Sheep;
import net.minecraft.world.entity.monster.skeleton.AbstractSkeleton;
import net.minecraft.world.entity.monster.skeleton.WitherSkeleton;
import net.minecraft.world.entity.monster.zombie.Zombie;
//?} else {
/*import net.minecraft.world.entity.animal.Chicken;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.entity.monster.AbstractSkeleton;
import net.minecraft.world.entity.monster.WitherSkeleton;
import net.minecraft.world.entity.monster.Zombie;
*///?}
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.monster.Endermite;
import net.minecraft.world.entity.monster.MagmaCube;
import net.minecraft.world.entity.monster.Shulker;
import net.minecraft.world.entity.monster.Slime;
import net.minecraft.world.entity.monster.piglin.AbstractPiglin;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/**
 * Defines species-accurate Half-Life 1 style gib chunks and props for each Minecraft mob family
 * so creepers drop explosive parts, slimes burst into gel, zombies use rotten flesh, and animals/villagers use meat.
 */
public enum GibProfile {
	SKELETON,
	WITHER_SKELETON,
	IRON_GOLEM,
	CREEPER,
	SLIME,
	MAGMA_CUBE,
	ZOMBIE_UNDEAD,
	GENERIC_UNDEAD,
	ARTHROPOD,
	ENDER,
	WARDEN,
	SHEEP_MEAT,
	CHICKEN_MEAT,
	PORK_MEAT,
	BEEF_MEAT,
	VILLAGER_HUMAN_MEAT;

	public static GibProfile forEntity(LivingEntity entity) {
		if (entity instanceof WitherSkeleton) {
			return WITHER_SKELETON;
		}
		if (entity instanceof AbstractSkeleton) {
			return SKELETON;
		}
		if (entity instanceof IronGolem) {
			return IRON_GOLEM;
		}
		if (entity instanceof Creeper) {
			return CREEPER;
		}
		if (entity instanceof MagmaCube) {
			return MAGMA_CUBE;
		}
		if (entity instanceof Slime) {
			return SLIME;
		}
		if (entity instanceof Zombie) {
			return ZOMBIE_UNDEAD;
		}
		//? if >=1.21 {
		if (entity.getType().is(EntityTypeTags.UNDEAD)) {
			return GENERIC_UNDEAD;
		}
		if (entity.getType().is(EntityTypeTags.ARTHROPOD)) {
			return ARTHROPOD;
		}
		//?} else {
		/*if (entity.getMobType() == MobType.UNDEAD) {
			return GENERIC_UNDEAD;
		}
		if (entity.getMobType() == MobType.ARTHROPOD) {
			return ARTHROPOD;
		}
		*///?}
		if (entity instanceof EnderMan || entity instanceof Endermite || entity instanceof Shulker) {
			return ENDER;
		}
		if (entity instanceof Warden) {
			return WARDEN;
		}
		if (entity instanceof Sheep) {
			return SHEEP_MEAT;
		}
		if (entity instanceof Chicken) {
			return CHICKEN_MEAT;
		}
		if (entity instanceof Pig || entity instanceof AbstractPiglin) {
			return PORK_MEAT;
		}
		//? if >=1.21.11 {
		if (entity instanceof AbstractCow || entity instanceof Animal) {
		//?} else {
		/*if (entity instanceof Cow || entity instanceof Animal) {
		*///?}
			return BEEF_MEAT;
		}
		return VILLAGER_HUMAN_MEAT;
	}

	public boolean isSkeletalOnly() {
		return this == SKELETON || this == WITHER_SKELETON;
	}

	public boolean hasSeveredLimbs() {
		return switch (this) {
			case SKELETON, WITHER_SKELETON, IRON_GOLEM, SLIME, MAGMA_CUBE -> false;
			default -> true;
		};
	}

	public boolean replaceHeadWithCustomSkull() {
		return this == CREEPER;
	}

	public Item pickPrimaryHeadItem() {
		return switch (this) {
			case WITHER_SKELETON -> Items.WITHER_SKELETON_SKULL;
			case SKELETON -> Items.SKELETON_SKULL;
			case IRON_GOLEM -> Items.CARVED_PUMPKIN;
			case CREEPER -> Items.CREEPER_HEAD;
			default -> null;
		};
	}

	public int chunkCount(RandomSource rng) {
		return switch (this) {
			case SKELETON, WITHER_SKELETON -> 7 + rng.nextInt(4);
			case IRON_GOLEM -> 6 + rng.nextInt(3);
			case CREEPER -> 7 + rng.nextInt(3);
			case SLIME, MAGMA_CUBE -> 7 + rng.nextInt(4);
			default -> 5 + rng.nextInt(4);
		};
	}

	public Item pickChunkItem(int index, int total, RandomSource rng) {
		return switch (this) {
			case SKELETON, WITHER_SKELETON -> Items.BONE;
			case IRON_GOLEM -> Items.IRON_INGOT;
			case CREEPER -> switch (index % 3) {
				case 0 -> Items.TNT;
				case 1 -> Items.REDSTONE;
				default -> Items.GUNPOWDER;
			};
			case SLIME -> (index < 2) ? Items.SLIME_BLOCK : Items.SLIME_BALL;
			case MAGMA_CUBE -> (index < 2) ? Items.MAGMA_BLOCK : (index == total - 1 ? Items.BLAZE_POWDER : Items.MAGMA_CREAM);
			case ZOMBIE_UNDEAD, GENERIC_UNDEAD -> (index == 0 || (total > 6 && index == total - 1)) ? Items.BONE : Items.ROTTEN_FLESH;
			case ARTHROPOD -> (index % 2 == 0) ? Items.SPIDER_EYE : Items.STRING;
			case ENDER -> Items.ENDER_PEARL;
			case WARDEN -> switch (index) {
				case 0, 1 -> Items.SCULK;
				case 2, 3 -> Items.ECHO_SHARD;
				default -> Items.BONE;
			};
			case SHEEP_MEAT -> (index == 0) ? Items.BONE : Items.MUTTON;
			case CHICKEN_MEAT -> (index == 0) ? Items.BONE : (index % 2 == 0 ? Items.FEATHER : Items.CHICKEN);
			case PORK_MEAT -> (index == 0) ? Items.BONE : Items.PORKCHOP;
			case BEEF_MEAT -> (index == 0) ? Items.BONE : Items.BEEF;
			case VILLAGER_HUMAN_MEAT -> {
				if (index == 0 || (total > 6 && index == total - 1)) {
					yield Items.BONE;
				}
				yield rng.nextBoolean() ? Items.BEEF : Items.PORKCHOP;
			}
		};
	}

	public RigidItemProp.PropKind propKindForChunk(Item item) {
		if (item == Items.BONE) {
			return RigidItemProp.PropKind.BONE_GIB;
		}
		if (item == Items.SKELETON_SKULL || item == Items.WITHER_SKELETON_SKULL) {
			return RigidItemProp.PropKind.SKULL_GIB;
		}
		if (item == Items.IRON_INGOT || item == Items.CARVED_PUMPKIN) {
			return RigidItemProp.PropKind.METAL_GIB;
		}
		if (item == Items.CREEPER_HEAD || item == Items.TNT || item == Items.REDSTONE || item == Items.GUNPOWDER || item == Items.ENDER_PEARL || item == Items.SCULK || item == Items.ECHO_SHARD || item == Items.STRING) {
			return RigidItemProp.PropKind.EXPLOSIVE_GIB;
		}
		if (item == Items.SLIME_BLOCK || item == Items.SLIME_BALL || item == Items.MAGMA_BLOCK || item == Items.MAGMA_CREAM || item == Items.BLAZE_POWDER) {
			return RigidItemProp.PropKind.SLIME_GIB;
		}
		return RigidItemProp.PropKind.FLESH_GIB;
	}
}
