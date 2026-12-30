package com.kineticragdoll.client.blood;

import net.minecraft.world.entity.LivingEntity;
//? if >=1.21.11 {
import net.minecraft.world.entity.animal.bee.Bee;
import net.minecraft.world.entity.animal.golem.CopperGolem;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.animal.golem.SnowGolem;
import net.minecraft.world.entity.monster.creaking.Creaking;
import net.minecraft.world.entity.monster.skeleton.AbstractSkeleton;
import net.minecraft.world.entity.monster.spider.Spider;
//?} else {
/*import net.minecraft.world.entity.animal.Bee;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.animal.SnowGolem;
import net.minecraft.world.entity.monster.AbstractSkeleton;
import net.minecraft.world.entity.monster.Spider;
*///?}
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.monster.Blaze;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.monster.Endermite;
import net.minecraft.world.entity.monster.Ghast;
import net.minecraft.world.entity.monster.MagmaCube;
import net.minecraft.world.entity.monster.Shulker;
import net.minecraft.world.entity.monster.Silverfish;
import net.minecraft.world.entity.monster.Slime;
import net.minecraft.world.entity.monster.Vex;
//? if >=1.21 {
import net.minecraft.world.entity.monster.breeze.Breeze;
//?}
import net.minecraft.world.entity.monster.warden.Warden;

/**
 * Defines mob-specific blood / ichor color palettes inspired by GTA IV's deep dark crimson
 * arterial tones while staying faithful to Minecraft creature anatomy.
 */
public record BloodProfile(
	boolean hasBlood,
	float r,
	float g,
	float b,
	float poolScale
) {
	public static final BloodProfile NONE = new BloodProfile(false, 0.0f, 0.0f, 0.0f, 0.0f);
	public static final BloodProfile CRIMSON = new BloodProfile(true, 0.48f, 0.03f, 0.035f, 1.0f);
	public static final BloodProfile INSECT_ICHOR = new BloodProfile(true, 0.16f, 0.36f, 0.10f, 0.85f);
	public static final BloodProfile ENDER_ICHOR = new BloodProfile(true, 0.36f, 0.07f, 0.52f, 0.90f);
	public static final BloodProfile SCULK_ICHOR = new BloodProfile(true, 0.05f, 0.34f, 0.40f, 1.25f);
	public static final BloodProfile SLIME_GEL = new BloodProfile(true, 0.30f, 0.64f, 0.22f, 1.05f);
	public static final BloodProfile CREEPER_SAP = new BloodProfile(true, 0.14f, 0.34f, 0.11f, 0.90f);

	public static BloodProfile forEntity(LivingEntity entity, boolean realisticMobColors) {
		if (!realisticMobColors) {
			return CRIMSON;
		}
		if (entity instanceof AbstractSkeleton
			|| entity instanceof IronGolem
			|| entity instanceof SnowGolem
			|| entity instanceof Blaze
			//? if >=1.21 {
			|| entity instanceof Breeze
			//?}
			|| entity instanceof Vex
			|| entity instanceof WitherBoss
			|| entity instanceof MagmaCube
			//? if >=1.21.11 {
			|| entity instanceof CopperGolem
			|| entity instanceof Creaking
			//?}
		) {
			return NONE;
		}
		if (entity instanceof Warden) {
			return SCULK_ICHOR;
		}
		if (entity instanceof EnderMan || entity instanceof Endermite || entity instanceof Shulker) {
			return ENDER_ICHOR;
		}
		if (entity instanceof Spider || entity instanceof Silverfish || entity instanceof Bee) {
			return INSECT_ICHOR;
		}
		if (entity instanceof Slime) {
			return SLIME_GEL;
		}
		if (entity instanceof Creeper) {
			return CREEPER_SAP;
		}
		if (entity instanceof Ghast) {
			return new BloodProfile(true, 0.44f, 0.04f, 0.05f, 1.45f);
		}
		return CRIMSON;
	}
}
