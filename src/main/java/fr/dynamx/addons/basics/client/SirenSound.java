package fr.dynamx.addons.basics.client;

import fr.dynamx.addons.basics.common.modules.BasicsAddonModule;
import fr.dynamx.api.audio.IDynamXSound;
import fr.dynamx.client.handlers.ClientEventHandler;
import fr.dynamx.client.sound.DynamXSoundHandler;
import fr.dynamx.common.entities.BaseVehicleEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.MathHelper;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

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
    private float sentPitch = 1f;

    /** Sirens currently playing, for the crowd volume (nearest two full, each further one quieter). */
    private static final List<SirenSound> ACTIVE = new ArrayList<>();
    private static final double CROWD_RANGE_SQ = 140.0 * 140.0;
    private static final double CROWD_FALLOFF = 0.4;
    private static final float MAX_GAIN_STEP = 0.05f;
    private float crowdGain = 1f;
    private int checkTicks;
    private boolean restartLogged;
    /** Fade-out after switching off: ticks left (-1 = not fading) and current volume factor. */
    private int fadeLeft = -1;
    private float fade = 1f;

    public SirenSound(BaseVehicleEntity<?> entity, BasicsAddonModule module) {
        this.entity = entity;
        this.module = module;
    }

    @Override
    public void update(DynamXSoundHandler handler) {
        // Siren Disconnect Stop (1.0.24, Saro 29.11.): world gone or replaced (connection lost, kick, rejoin) -> stop for good
        if (BasicsAddonConfig.sirenDisconnectStop && !isInCurrentWorld()) {
            fadeLeft = -1;
            fade = 1f;
            ACTIVE.remove(this);
            handler.stopSound(this);
            return;
        }
        handler.setPosition(this, (float) entity.posX, (float) entity.posY, (float) entity.posZ);

        // Siren Fade Out (1.0.23, Saro 28.11.): switched off, the siren dies away over a short tail instead of a hard cut
        if (!entity.isDead && !module.isSirenOn() && BasicsAddonConfig.sirenFadeOutTicks > 0) {
            if (fadeLeft < 0) fadeLeft = BasicsAddonConfig.sirenFadeOutTicks;
            if (fadeLeft > 0) {
                fadeLeft--;
                fade = fadeLeft / (float) BasicsAddonConfig.sirenFadeOutTicks;
                handler.setSoundVolume(this, getVolume());
                lastVolume = -1;
                return;
            }
        }
        if (entity.isDead || !module.isSirenOn()) {
            fadeLeft = -1;
            fade = 1f;
            ACTIVE.remove(this);
            handler.stopSound(this);
            return;
        }
        if (fadeLeft >= 0) {
            // switched on again during the tail
            fadeLeft = -1;
            fade = 1f;
            lastVolume = -1;
        }
        // Siren Restart (1.0.22): DynamX keeps a siren in its playing list even when the sound system had no free
        // channel for it (many engines around) - it then stays silent for good while an older siren keeps playing
        // (Saro 28.11.: only the first car of a column was heard). Once a second: really playing? Else restart.
        if (BasicsAddonConfig.sirenRestart && ++checkTicks % 20 == 0) {
            paulscode.sound.SoundSystem ss = handler.getMcSoundSystem();
            if (ss != null && !ss.playing(getSoundUniqueName())) {
                if (!restartLogged) {
                    restartLogged = true;
                    org.apache.logging.log4j.LogManager.getLogger("BasicsAddon").info("[Siren] {} was not really playing - restarting", getSoundUniqueName());
                }
                ACTIVE.remove(this);
                handler.stopSound(this);
                return;
            }
        }
        updateCrowd();
        if (BasicsAddonConfig.fixSirenVolume || BasicsAddonConfig.sirenCrowdVolume) {
            float v = getVolume();
            if (v != lastVolume) {
                lastVolume = v;
                handler.setSoundVolume(this, v);
            }
        }
        updateDoppler(handler);
    }

    /** False once the client left the world of this vehicle or the connection to the server is closed. */
    boolean isInCurrentWorld() {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.world == null || mc.player == null || entity.world != mc.world)
            return false;
        net.minecraft.client.network.NetHandlerPlayClient con = mc.getConnection();
        return con == null || con.getNetworkManager().isChannelOpen() || mc.isSingleplayer();
    }

    private void updateCrowd() {
        float target = 1f;
        Minecraft mc = Minecraft.getMinecraft();
        Entity listener = mc.getRenderViewEntity() != null ? mc.getRenderViewEntity() : mc.player;
        if (BasicsAddonConfig.sirenCrowdVolume && listener != null) {
            double my = entity.getDistanceSq(listener.posX, listener.posY, listener.posZ);
            int rank = 0;
            for (Iterator<SirenSound> it = ACTIVE.iterator(); it.hasNext(); ) {
                SirenSound o = it.next();
                if (o == this)
                    continue;
                if (o.entity.isDead || o.entity.world != entity.world) {
                    it.remove();
                    continue;
                }
                double od = o.entity.getDistanceSq(listener.posX, listener.posY, listener.posZ);
                if (od > CROWD_RANGE_SQ)
                    continue;
                if (od < my || (od == my && o.entity.getEntityId() < entity.getEntityId()))
                    rank++;
            }
            // Saro 28.11. (Dreh): two equally loud sirens overlapping sounded awful -> by default only the nearest is full
            int full = Math.max(1, BasicsAddonConfig.sirenCrowdFull);
            if (rank >= full)
                target = (float) Math.pow(BasicsAddonConfig.sirenCrowdFalloff, rank - full + 1);
        }
        crowdGain += MathHelper.clamp(target - crowdGain, -MAX_GAIN_STEP, MAX_GAIN_STEP);
    }

    private void updateDoppler(DynamXSoundHandler handler) {
        float target = 1f;
        Minecraft mc = Minecraft.getMinecraft();
        Entity listener = mc.getRenderViewEntity() != null ? mc.getRenderViewEntity() : mc.player;
        if (!BasicsAddonConfig.sirenDoppler || listener == null) {
            histCount = 0;
            pitch = 1f;
            applyPitch(handler);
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
                    // Camera and players fly far faster than people move: their own motion only partly (Saro 28.11.)
                    vl = MathHelper.clamp(vl, -150, 150) * BasicsAddonConfig.sirenDopplerListener;
                    double raw = (SPEED_OF_SOUND + vl) / (SPEED_OF_SOUND - vs);
                    target = (float) MathHelper.clamp(1.0 + (raw - 1.0) * BasicsAddonConfig.sirenDopplerStrength, 0.5, 2.0);
                } else {
                    target = pitch;
                }
            } else {
                target = pitch;
            }
        }
        pitch = pitch + MathHelper.clamp(target - pitch, -MAX_PITCH_STEP, MAX_PITCH_STEP);
        applyPitch(handler);
    }

    private void applyPitch(DynamXSoundHandler handler) {
        float out = (float) MathHelper.clamp(pitch * detune(), 0.5, 2.0);
        if (out != sentPitch) {
            sentPitch = out;
            handler.setPitch(this, out);
        }
    }

    /** Fixed per-vehicle pitch step (-4/-2/0/+2/+4 %) from the network entity id: same on every client, no randomness. */
    private float detune() {
        if (!BasicsAddonConfig.sirenDetune)
            return 1f;
        int h = entity.getEntityId() * 0x9E3779B9;
        h ^= h >>> 16;
        h *= 0x85EBCA6B;
        h ^= h >>> 13;
        // 1.0.21: seven steps of 2.5 % (-7.5 .. +7.5 %); 2 % steps still sounded alike (Saro 28.11.)
        int step = Integer.remainderUnsigned(h, 7) - 3;
        return (float) (1.0 + step * 0.025 * BasicsAddonConfig.sirenDetuneStrength);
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
        sentPitch = 1f;
        crowdGain = 1f;
        checkTicks = 0;
        fadeLeft = -1;
        fade = 1f;
        if (!ACTIVE.contains(this))
            ACTIVE.add(this);
    }

    @Override
    public boolean tryStop() {
        ACTIVE.remove(this);
        return true;
    }

    @Override
    public float getVolume() {
        if (BasicsAddonConfig.fixSirenVolume)
            return (float) BasicsAddonConfig.sirenVolume * crowdGain * fade;
        return (float) (BasicsAddonConfig.sirenVolume * 5.0) * crowdGain * fade;
    }

    @Override
    public float getDistanceToPlayer() {
        return entity.getDistance(ClientEventHandler.MC.player);
    }

    @Override
    public void onMuted() {
    }
}
