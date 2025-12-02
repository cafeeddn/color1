package org.color;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerToggleSneakEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;
import java.util.stream.Collectors;

public class Color extends JavaPlugin implements Listener, CommandExecutor {

    // ====== 설정 상수 ======
    private static final String WORLD_NAME = "world"; // 실제 월드 이름으로 수정
    private static final int ARENA_CENTER_X = 77;
    private static final int ARENA_CENTER_Z = 267;
    private static final int ARENA_FLOOR_Y = 60;

    private static final int ARENA_WIDTH = 57;  // X 방향
    private static final int ARENA_HEIGHT = 34; // Z 방향

    private static final int START_TP_X = 77;
    private static final int START_TP_Y = 63;
    private static final int START_TP_Z = 267;

    private static final int TIME_LIMIT_SECONDS = 180;
    private static final int HOLD_TICKS = 40; // 2초 (1초 = 20틱)


    // ====== 게임 상태 ======
    private WhaleGame currentGame;
    private boolean[][] targetPattern; // [z][x] : true = LIGHT_BLUE, false = WHITE

    @Override
    public void onEnable() {
        getLogger().info("WhaleFlip enabled");
        getServer().getPluginManager().registerEvents(this, this);
        getCommand("whale").setExecutor(this);
    }

    @Override
    public void onDisable() {
        if (currentGame != null) {
            currentGame.forceEnd("플러그인이 비활성화되어 게임이 강제 종료되었습니다.");
        }
    }

    // ====== 명령어 처리 ======
    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!command.getName().equalsIgnoreCase("whale")) return false;

        if (!(sender instanceof Player)) {
            sender.sendMessage("플레이어만 사용할 수 있습니다.");
            return true;
        }

        Player player = (Player) sender;

        if (args.length == 0 || args[0].equalsIgnoreCase("start")) {
            startGameCommand(player);
            return true;
        }

        player.sendMessage("사용법: /whale start");
        return true;
    }

    private void startGameCommand(Player starter) {
        if (currentGame != null) {
            starter.sendMessage("이미 진행 중인 게임이 있습니다.");
            return;
        }

        World world = Bukkit.getWorld(WORLD_NAME);
        if (world == null) {
            starter.sendMessage("월드 '" + WORLD_NAME + "' 을(를) 찾을 수 없습니다. 코드 상단 상수를 수정하세요.");
            return;
        }

        // 시작 위치 기준으로 가까운 4명 뽑기 (starter 포함)
        List<Player> candidates = world.getPlayers();
        Location base = starter.getLocation();

        List<Player> participants = candidates.stream()
                .sorted(Comparator.comparingDouble(p -> p.getLocation().distanceSquared(base)))
                .filter(p -> p.getLocation().distanceSquared(base) <= 20 * 20) // 20블럭 이내
                .limit(4)
                .collect(Collectors.toList());

        if (participants.size() == 0) {
            starter.sendMessage("주변에 참가할 플레이어가 없습니다.");
            return;
        }

        // 처음 시작할 때 targetPattern이 없으면, 현재 필드 상태를 정답 패턴으로 저장
        if (targetPattern == null) {
            targetPattern = scanCurrentPattern(world);
            starter.sendMessage("현재 필드를 고래 정답 패턴으로 기록했습니다. 이제 필드를 섞어서 게임을 시작합니다.");
        }

        // 필드를 targetPattern 기준으로 랜덤 섞기
        scrambleField(world);

        currentGame = new WhaleGame(world, participants);
        currentGame.start();

        getLogger().info("Whale game started with " + participants.size() + " players.");
    }

    // ====== 필드 스캔 / 섞기 ======
    private boolean[][] scanCurrentPattern(World world) {
        boolean[][] pattern = new boolean[ARENA_HEIGHT][ARENA_WIDTH];

        int minX = ARENA_CENTER_X - ARENA_WIDTH / 2;
        int minZ = ARENA_CENTER_Z - ARENA_HEIGHT / 2;

        for (int dz = 0; dz < ARENA_HEIGHT; dz++) {
            for (int dx = 0; dx < ARENA_WIDTH; dx++) {
                Material type = world.getBlockAt(minX + dx, ARENA_FLOOR_Y, minZ + dz).getType();
                boolean isBlue = (type == Material.LIGHT_BLUE_CONCRETE);
                pattern[dz][dx] = isBlue;
            }
        }

        return pattern;
    }

    private void scrambleField(World world) {
        if (targetPattern == null) return;

        Random random = new Random();
        int minX = ARENA_CENTER_X - ARENA_WIDTH / 2;
        int minZ = ARENA_CENTER_Z - ARENA_HEIGHT / 2;

        for (int dz = 0; dz < ARENA_HEIGHT; dz++) {
            for (int dx = 0; dx < ARENA_WIDTH; dx++) {
                boolean targetBlue = targetPattern[dz][dx];

                // 50% 확률로 정답 상태 유지, 50%는 뒤집어서 섞기
                boolean startBlue = random.nextBoolean() ? targetBlue : !targetBlue;

                Material mat = startBlue ? Material.LIGHT_BLUE_CONCRETE : Material.WHITE_CONCRETE;
                world.getBlockAt(minX + dx, ARENA_FLOOR_Y, minZ + dz).setType(mat, false);
            }
        }
    }

    // 좌표 → 인덱스 변환
    private boolean isInsideArena(int x, int y, int z) {
        if (y != ARENA_FLOOR_Y) return false;

        int minX = ARENA_CENTER_X - ARENA_WIDTH / 2;
        int minZ = ARENA_CENTER_Z - ARENA_HEIGHT / 2;

        return x >= minX && x < minX + ARENA_WIDTH && z >= minZ && z < minZ + ARENA_HEIGHT;
    }

    private int getArenaXIndex(int x) {
        int minX = ARENA_CENTER_X - ARENA_WIDTH / 2;
        return x - minX;
    }

    private int getArenaZIndex(int z) {
        int minZ = ARENA_CENTER_Z - ARENA_HEIGHT / 2;
        return z - minZ;
    }

    // ====== 이벤트 전달 ======

    @EventHandler
    public void onToggleSneak(PlayerToggleSneakEvent event) {
        if (currentGame != null) {
            currentGame.handleSneakToggle(event.getPlayer(), event.isSneaking());
        }
    }

    @EventHandler
    public void onMove(PlayerMoveEvent event) {
        if (currentGame != null) {
            currentGame.handleMove(event.getPlayer(),
                    event.getFrom(), event.getTo());
        }
    }

    // ====== 내부 클래스: 한 판의 게임 관리 ======
    private class WhaleGame {

        private final World world;
        private final Set<UUID> players = new HashSet<>();
        private final Map<UUID, Location> originalLocations = new HashMap<>();
        private final Map<UUID, PendingFlip> pendingFlips = new HashMap<>();

        private BossBar bossBar;
        private BukkitTask timerTask;
        private BukkitTask hintTask;

        private int timeLeft;
        private int matchedCount;
        private final int totalCells;

        WhaleGame(World world, List<Player> participants) {
            this.world = world;
            for (Player p : participants) {
                players.add(p.getUniqueId());
            }
            this.totalCells = ARENA_WIDTH * ARENA_HEIGHT;
        }

        void start() {
            // 원래 위치 저장 + 게임장으로 텔레포트
            int index = 0;
            for (UUID uuid : players) {
                Player p = Bukkit.getPlayer(uuid);
                if (p == null) continue;

                originalLocations.put(uuid, p.getLocation().clone());

                // 시작 위치에서 약간씩 흩어지게
                double offsetX = (index % 2) * 0.5;
                double offsetZ = (index / 2) * 0.5;
                Location tp = new Location(world, START_TP_X + offsetX, START_TP_Y, START_TP_Z + offsetZ);
                p.teleport(tp);
                index++;

                p.sendTitle("§b고래를 그려라!", "§f2초 동안 shift를 눌러 블록 색을 뒤집으세요!", 10, 60, 20);
            }

            // 보스바 생성
            bossBar = Bukkit.createBossBar("고래 뒤집기 진행도", BarColor.BLUE, BarStyle.SEGMENTED_10);
            for (UUID uuid : players) {
                Player p = Bukkit.getPlayer(uuid);
                if (p != null) bossBar.addPlayer(p);
            }

            // 현재 필드 기준으로 matchedCount 계산
            recalcMatchedCount();

            timeLeft = TIME_LIMIT_SECONDS;
            updateBossBar();

            // 타이머 태스크
            timerTask = new BukkitRunnable() {
                @Override
                public void run() {
                    timeLeft--;
                    updateBossBar();

                    if (timeLeft <= 0) {
                        end(false, "시간 초과! 다음 팀에게 기회를 넘깁니다.");
                    }
                }
            }.runTaskTimer(Color.this, 20L, 20L); // 1초마다

            // 힌트 파티클 태스크
            hintTask = new BukkitRunnable() {
                @Override
                public void run() {
                    showHintParticles();
                }
            }.runTaskTimer(Color.this, 20L, 20L); // 1초마다
        }

        private void recalcMatchedCount() {
            matchedCount = 0;
            if (targetPattern == null) return;

            int minX = ARENA_CENTER_X - ARENA_WIDTH / 2;
            int minZ = ARENA_CENTER_Z - ARENA_HEIGHT / 2;

            for (int dz = 0; dz < ARENA_HEIGHT; dz++) {
                for (int dx = 0; dx < ARENA_WIDTH; dx++) {
                    Material type = world.getBlockAt(minX + dx, ARENA_FLOOR_Y, minZ + dz).getType();
                    boolean isBlue = (type == Material.LIGHT_BLUE_CONCRETE);
                    if (isBlue == targetPattern[dz][dx]) {
                        matchedCount++;
                    }
                }
            }
        }

        private void updateBossBar() {
            if (bossBar == null) return;

            double progress = (double) matchedCount / (double) totalCells;
            if (progress < 0) progress = 0;
            if (progress > 1) progress = 1;

            int percent = (int) Math.round(progress * 100.0);

            bossBar.setProgress(progress);
            bossBar.setTitle("§b고래 뒤집기 §f| 진행도: §a" + percent + "% §f| 남은 시간: §e" + timeLeft + "s");
        }

        private void showHintParticles() {
            if (targetPattern == null) return;

            for (UUID uuid : players) {
                Player p = Bukkit.getPlayer(uuid);
                if (p == null || !p.isOnline()) continue;

                Location loc = p.getLocation();
                int baseX = loc.getBlockX();
                int baseZ = loc.getBlockZ();

                int radius = 3;

                for (int x = baseX - radius; x <= baseX + radius; x++) {
                    for (int z = baseZ - radius; z <= baseZ + radius; z++) {
                        if (!isInsideArena(x, ARENA_FLOOR_Y, z)) continue;

                        int ix = getArenaXIndex(x);
                        int iz = getArenaZIndex(z);

                        boolean targetBlue = targetPattern[iz][ix];
                        Material type = world.getBlockAt(x, ARENA_FLOOR_Y, z).getType();
                        boolean currentBlue = (type == Material.LIGHT_BLUE_CONCRETE);

                        if (currentBlue != targetBlue) {
                            // 뒤집어야 하는 블럭 위에 파티클 표시 (플레이어에게만 보이는 파티클)
                            Location particleLoc = new Location(world, x + 0.5, ARENA_FLOOR_Y + 1.2, z + 0.5);
                            p.spawnParticle(Particle.HAPPY_VILLAGER, particleLoc, 2, 0.1, 0.1, 0.1, 0);
                        }
                    }
                }
            }
        }

        // ====== 3초 쉬프트 처리 ======

        void handleSneakToggle(Player player, boolean isSneaking) {
            if (!players.contains(player.getUniqueId())) return;

            if (isSneaking) {
                // 새로 웅크리기 시작
                startFlipTimer(player);
            } else {
                // 웅크리기 해제 → 기존 작업 취소
                cancelPendingFlip(player.getUniqueId());
            }
        }

        void handleMove(Player player, Location from, Location to) {
            if (!players.contains(player.getUniqueId())) return;
            if (from == null || to == null) return;

            // 다른 블럭으로 이동했는지 체크
            if (from.getBlockX() != to.getBlockX()
                    || from.getBlockY() != to.getBlockY()
                    || from.getBlockZ() != to.getBlockZ()) {

                // 발 밑 블럭이 바뀌면 대기중이던 flip 취소
                cancelPendingFlip(player.getUniqueId());
            }
        }

        private void startFlipTimer(Player player) {
            UUID uuid = player.getUniqueId();

            // 기존거 있으면 먼저 정리
            cancelPendingFlip(uuid);

            Location loc = player.getLocation();
            int x = loc.getBlockX();
            int y = loc.getBlockY() - 1;
            int z = loc.getBlockZ();

            if (!isInsideArena(x, y, z)) return;

            Material type = world.getBlockAt(x, y, z).getType();
            if (type != Material.WHITE_CONCRETE && type != Material.LIGHT_BLUE_CONCRETE) {
                return;
            }

            PendingFlip pending = new PendingFlip(x, y, z, null);
            BukkitTask task = new BukkitRunnable() {
                @Override
                public void run() {
                    // 아직도 웅크리는 중이고, 같은 블럭 위에 있는지 확인
                    if (!player.isOnline() || !player.isSneaking()) {
                        return;
                    }

                    Location cur = player.getLocation();
                    int cx = cur.getBlockX();
                    int cy = cur.getBlockY() - 1;
                    int cz = cur.getBlockZ();

                    if (cx == x && cy == y && cz == z) {
                        flipBlock(player, x, y, z);
                    }
                }
            }.runTaskLater(Color.this, HOLD_TICKS); // 홀드 시간 상수 사용
            // 2초 = 40틱

            pending.task = task;
            pendingFlips.put(uuid, pending);
        }

        private void cancelPendingFlip(UUID uuid) {
            PendingFlip pending = pendingFlips.remove(uuid);
            if (pending != null && pending.task != null) {
                pending.task.cancel();
            }
        }

        private void flipBlock(Player player, int x, int y, int z) {
            if (!isInsideArena(x, y, z)) return;
            if (targetPattern == null) return;

            int ix = getArenaXIndex(x);
            int iz = getArenaZIndex(z);

            boolean targetBlue = targetPattern[iz][ix];

            Material currentType = world.getBlockAt(x, y, z).getType();
            boolean currentBlue = (currentType == Material.LIGHT_BLUE_CONCRETE);

            boolean wasMatch = (currentBlue == targetBlue);

            // 실제 블럭 뒤집기
            Material newType;
            if (currentType == Material.WHITE_CONCRETE) {
                newType = Material.LIGHT_BLUE_CONCRETE;
            } else if (currentType == Material.LIGHT_BLUE_CONCRETE) {
                newType = Material.WHITE_CONCRETE;
            } else {
                return;
            }

            world.getBlockAt(x, y, z).setType(newType, false);

            boolean nowBlue = (newType == Material.LIGHT_BLUE_CONCRETE);
            boolean nowMatch = (nowBlue == targetBlue);

            if (wasMatch && !nowMatch) {
                matchedCount--;
            } else if (!wasMatch && nowMatch) {
                matchedCount++;
            }

            updateBossBar();

            // 완료 체크
            if (matchedCount >= totalCells) {
                end(true, player.getName() + "의 마지막 한 수! 고래 완성 성공!");
            }
        }

        // ====== 게임 종료 ======

        private void end(boolean success, String message) {
            // 중복 종료 방지
            if (currentGame != this) return;

            // 태스크 정리
            if (timerTask != null) timerTask.cancel();
            if (hintTask != null) hintTask.cancel();

            for (UUID uuid : new HashSet<>(pendingFlips.keySet())) {
                cancelPendingFlip(uuid);
            }

            // 플레이어들 처리
            for (UUID uuid : players) {
                Player p = Bukkit.getPlayer(uuid);
                if (p == null) continue;

                Location origin = originalLocations.get(uuid);
                if (origin != null) {
                    p.teleport(origin);
                }

                p.sendTitle(
                        success ? "§a성공!" : "§c실패!",
                        "§f" + message,
                        10, 60, 20
                );
            }

            if (bossBar != null) {
                bossBar.removeAll();
            }

            currentGame = null;
        }

        void forceEnd(String reason) {
            if (timerTask != null) timerTask.cancel();
            if (hintTask != null) hintTask.cancel();

            for (UUID uuid : players) {
                Player p = Bukkit.getPlayer(uuid);
                if (p == null) continue;
                p.sendMessage("고래 그리기 게임이 강제 종료되었습니다: " + reason);
            }

            if (bossBar != null) bossBar.removeAll();
            currentGame = null;
        }

        private class PendingFlip {
            final int x, y, z;
            BukkitTask task;

            PendingFlip(int x, int y, int z, BukkitTask task) {
                this.x = x;
                this.y = y;
                this.z = z;
                this.task = task;
            }
        }
    }
}
