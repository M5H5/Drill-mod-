package net.mido.drillmod;

import java.util.Iterator;
import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/**
 * Keeps the chunks around a working machine loaded AND ticking, even when no player is near
 * (the same thing the /forceload command does). Only chunks this machine forced itself are ever released.
 */
final class ChunkKeeper {
	private ChunkKeeper() { }

	static long key(int chunkX, int chunkZ) {
		return ((long) chunkX & 0xFFFFFFFFL) | (((long) chunkZ & 0xFFFFFFFFL) << 32);
	}

	private static int chunkX(long key) {
		return (int) (key & 0xFFFFFFFFL);
	}

	private static int chunkZ(long key) {
		return (int) (key >>> 32);
	}

	/** Force the chunks within `radius` of pos; let go of chunks we forced earlier that are no longer needed. */
	static void keep(ServerLevel level, Set<Long> forced, BlockPos pos, int radius) {
		int cx = pos.getX() >> 4;
		int cz = pos.getZ() >> 4;
		Set<Long> want = new java.util.HashSet<>();
		for (int dx = -radius; dx <= radius; dx++) {
			for (int dz = -radius; dz <= radius; dz++) {
				want.add(key(cx + dx, cz + dz));
			}
		}
		for (Iterator<Long> it = forced.iterator(); it.hasNext();) {
			long k = it.next();
			if (!want.contains(k)) {
				level.setChunkForced(chunkX(k), chunkZ(k), false);
				it.remove();
			}
		}
		var existing = level.getForcedChunks();
		for (long k : want) {
			boolean mine = forced.contains(k);
			if (!existing.contains(k)) {
				level.setChunkForced(chunkX(k), chunkZ(k), true);
				forced.add(k);
			} else if (!mine) {
				continue; // someone else (e.g. /forceload) already holds it: leave it alone
			}
		}
	}

	static void release(ServerLevel level, Set<Long> forced) {
		for (long k : forced) {
			level.setChunkForced(chunkX(k), chunkZ(k), false);
		}
		forced.clear();
	}
}
