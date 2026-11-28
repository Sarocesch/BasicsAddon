package fr.dynamx.addons.basics.client;

import fr.dynamx.addons.basics.common.modules.BasicsAddonModule;
import fr.dynamx.api.audio.IDynamXSound;
import fr.dynamx.client.handlers.ClientEventHandler;
import fr.dynamx.client.sound.DynamXSoundHandler;
import fr.dynamx.common.entities.BaseVehicleEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.MathHelper;

public class SirenSound implements IDynamXSound {
    private final BaseVehicleEntity<?> entity;
    private final BasicsAddonModule module;
    private float lastVolume = -1;

    private static final int WINDOW = 8;
    private static final double TICK = 0.05;
    private static final double SPEED_OF_SOUND = 343.0;
    private static final double MAX_JUMP_SQ = 3.0 * 3.0;
    private static final float MAX_PITCH_STEP = 0.025f;
    private final double[] srcHist = new double[WINDOW * 3];
    private final double[] lisHist = new double[WINDOW * 3];
    private int histCount;
    private int histHead;
    private Entity lastListener;
    private float pitch = 1f;

    public SirenSound(BaseVehicleEntity<?> entity, BasicsAddonModule module) {
        this.entity = entity;
        this.module = module;
    }

    @Override
    public void update(DynamXSoundHandler handler) {
        handler.setPosition(this, (float) entity.posX, (float) entity.posY, (float) entity.posZ);

        if (entity.isDead || !module.isSirenOn()) {
            handler.stopSound(this);
            return;
        }
        if (BasicsAddonConfig.fixSirenVolume) {
            float v = getVolume();
            if (v != lastVolume) {
                lastVolume = v;
                handler.setSoundVolume(this, v);
            }
        }
        updateDoppler(handler);
    }

    private void updateDoppler(DynamXSoundHandler handler) {
        float target = 1f;
        Minecraft mc = Minecraft.getMinecraft();
        Entity listener = mc.getRenderViewEntity() != null ? mc.getRenderViewEntity() : mc.player;
        if (!BasicsAddonConfig.sirenDoppler || listener == null) {
            histCount = 0;
            if (pitch != 1f) {
                pitch = 1f;
                handler.setPitch(this, 1f);
            }
            return;
        }
        if (listener != lastListener) {
            lastListener = listener;
            histCount = 0;
        }
        if (listener.getLowestRidingEntity() == entity) {
            histCount = 0;
        } else {
            if (histCount > 0) {
                int last = ((histHead - 1 + WINDOW) % WINDOW) * 3;
                if (distSq(srcHist, last, entity.posX, entity.posY, entity.posZ) > MAX_JUMP_SQ
                        || distSq(lisHist, last, listener.posX, listener.posY, listener.posZ) > MAX_JUMP_SQ)
                    histCount = 0;
            }
            int i = histHead * 3;
            srcHist[i] = entity.posX;
            srcHist[i + 1] = entity.posY;
            srcHist[i + 2] = entity.posZ;
            lisHist[i] = listener.posX;
            lisHist[i + 1] = listener.posY;
            lisHist[i + 2] = listener.posZ;
            histHead = (histHead + 1) % WINDOW;
            if (histCount < WINDOW)
                histCount++;
            if (histCount >= 4) {
                int o = ((histHead - histCount + WINDOW) % WINDOW) * 3;
                double dt = (histCount - 1) * TICK;
                double ux = listener.posX - entity.posX, uy = listener.posY - entity.posY, uz = listener.posZ - entity.posZ;
                double len = Math.sqrt(ux * ux + uy * uy + uz * uz);
                if (len > 0.5) {
                    ux /= len;
                    uy /= len;
                    uz /= len;
                    double vs = ((entity.posX - srcHist[o]) * ux + (entity.posY - srcHist[o + 1]) * uy + (entity.posZ - srcHist[o + 2]) * uz) / dt;
                    double vl = -((listener.posX - lisHist[o]) * ux + (listener.posY - lisHist[o + 1]) * uy + (listener.posZ - lisHist[o + 2]) * uz) / dt;
                    vs = MathHelper.clamp(vs, -150, 150);
                    vl = MathHelper.clamp(vl, -150, 150);
                    double raw = (SPEED_OF_SOUND + vl) / (SPEED_OF_SOUND - vs);
                    target = (float) MathHelper.clamp(1.0 + (raw - 1.0) * BasicsAddonConfig.sirenDopplerStrength, 0.5, 2.0);
                } else {
                    target = pitch;
                }
            } else {
                target = pitch;
            }
        }
        float next = pitch + MathHelper.clamp(target - pitch, -MAX_PITCH_STEP, MAX_PITCH_STEP);
        if (next != pitch) {
            pitch = next;
            handler.setPitch(this, pitch);
        }
    }

    private static double distSq(double[] h, int i, double x, double y, double z) {
        double dx = h[i] - x, dy = h[i + 1] - y, dz = h[i + 2] - z;
        return dx * dx + dy * dy + dz * dz;
    }

    @Override
    public String getSoundUniqueName() {
        return entity.getEntityId() + "_" + module.getInfos().sirenSound;
    }

    @Override
    public void onStarted() {
        histCount = 0;
        lastListener = null;
        pitch = 1f;
    }

    @Override
    public boolean tryStop() {
        return true;
    }

    @Override
    public float getVolume() {
        if (BasicsAddonConfig.fixSirenVolume)
            return (float) BasicsAddonConfig.sirenVolume;
        return (float) (BasicsAddonConfig.sirenVolume * 5.0);
    }

    @Override
    public float getDistanceToPlayer() {
        return entity.getDistance(ClientEventHandler.MC.player);
    }

    @Override
    public void onMuted() {
    }
}
