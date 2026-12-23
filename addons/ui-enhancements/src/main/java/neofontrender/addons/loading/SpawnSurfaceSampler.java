package neofontrender.addons.loading;

import net.minecraft.block.material.MapColor;
import net.minecraft.block.state.IBlockState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.chunk.Chunk;

final class SpawnSurfaceSampler {
    // The same 16 columns feed all three resolutions. Never request a neighbouring chunk.
    static int[] sample(Chunk chunk, int scale, boolean shade) {
        int[] pixels = new int[scale * scale];
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int step = 16 / scale;
        for (int row = 0; row < scale; row++) for (int col = 0; col < scale; col++) {
            int r = 0, g = 0, b = 0, n = 0;
            for (int z = row * step + 2; z < (row + 1) * step; z += 4) {
                for (int x = col * step + 2; x < (col + 1) * step; x += 4) {
                    int top = Math.min(255, chunk.getHeightValue(x, z));
                    for (int y = top; y >= Math.max(0, top - 16); y--) {
                        pos.setPos(chunk.x * 16 + x, y, chunk.z * 16 + z);
                        IBlockState state = chunk.getBlockState(pos);
                        MapColor color = state.getMapColor(chunk.getWorld(), pos);
                        if (color == null || color == MapColor.AIR) continue;
                        int rgb = color.colorValue;
                        float light = shade ? Math.max(.75F, Math.min(1.2F, 1 + (y - 64) / 160F)) : 1;
                        r += Math.min(255, (rgb >> 16 & 255) * light);
                        g += Math.min(255, (rgb >> 8 & 255) * light);
                        b += Math.min(255, (rgb & 255) * light);
                        n++;
                        break;
                    }
                }
            }
            if (n > 0) pixels[row * scale + col] = 0xff000000 | (r / n << 16) | (g / n << 8) | b / n;
        }
        return pixels;
    }
}
