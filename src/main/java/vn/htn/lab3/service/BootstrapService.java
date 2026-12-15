package vn.htn.lab3.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;
import vn.htn.lab3.config.AppProperties;
import vn.htn.lab3.domain.Device;
import vn.htn.lab3.domain.LedContent;
import vn.htn.lab3.domain.Profile;
import vn.htn.lab3.repo.DeviceRepository;
import vn.htn.lab3.repo.FarmSettingsRepository;
import vn.htn.lab3.repo.LedContentRepository;
import vn.htn.lab3.supabase.SupabaseAdminClient;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.time.Instant;
import java.util.Enumeration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Component
public class BootstrapService {

    private static final Logger log = LoggerFactory.getLogger(BootstrapService.class);

    private final AppProperties props;
    private final SupabaseAdminClient supabaseAdminClient;
    private final UserService userService;
    private final DeviceRepository deviceRepository;
    private final DeviceService deviceService;
    private final FarmSettingsRepository farmSettingsRepository;
    private final FarmService farmService;
    private final LedContentRepository ledContentRepository;
    private final LedService ledService;
    private final ObjectMapper objectMapper;

    @Value("${server.port:8080}")
    private int serverPort;

    public BootstrapService(
            AppProperties props,
            SupabaseAdminClient supabaseAdminClient,
            UserService userService,
            DeviceRepository deviceRepository,
            DeviceService deviceService,
            FarmSettingsRepository farmSettingsRepository,
            FarmService farmService,
            LedContentRepository ledContentRepository,
            LedService ledService,
            ObjectMapper objectMapper
    ) {
        this.props = props;
        this.supabaseAdminClient = supabaseAdminClient;
        this.userService = userService;
        this.deviceRepository = deviceRepository;
        this.deviceService = deviceService;
        this.farmSettingsRepository = farmSettingsRepository;
        this.farmService = farmService;
        this.ledContentRepository = ledContentRepository;
        this.ledService = ledService;
        this.objectMapper = objectMapper;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onReady() {
        try {
            ensureAdminAndDemo();
            publishInitialRetainedStates();
        } catch (Exception ex) {
            log.warn("Bootstrap warning (you can still use the server): {}", ex.getMessage());
        }
        printAccessUrls();
    }

    private void ensureAdminAndDemo() {
        String adminEmail = props.bootstrap().adminEmail();
        String adminPassword = props.bootstrap().adminPassword();
        if (adminEmail != null && !adminEmail.isBlank() && adminPassword != null && !adminPassword.isBlank()) {
            ensureUser(adminEmail, adminPassword, "Quản trị viên", "ADMIN");
        }

        if (!props.bootstrap().seedDemo()) {
            return;
        }

        Profile user1 = ensureUser("user1@htnlab3.local", "User123456!", "Nguyễn Văn A (Nông trại & LED)", "USER");
        Profile user2 = ensureUser("user2@htnlab3.local", "User123456!", "Trần Thị B (Quảng cáo LED)", "USER");

        seedDevice("farm-01", "farm", "Nhà kính số 1", "Khu A - Nông trại mẫu", user1.getId(), null);
        seedDevice("led-01", "led", "Bảng LED Cổng Chính", "Mặt tiền khu A", user1.getId(), List.of(
                Map.of("text", "Nông sản sạch Đà Lạt - Mở cửa 7h-21h", "effect", "SCROLL_LEFT", "speed", 50, "pause", 1500),
                Map.of("text", "Giảm giá 20% cuối tuần!", "effect", "BLINK", "speed", 60, "pause", 2000)
        ));
        seedDevice("led-02", "led", "Bảng LED Quầy Thu Ngân", "Cửa hàng số 2", user2.getId(), List.of(
                Map.of("text", "Cà phê rang xay nguyên chất", "effect", "SCROLL_LEFT", "speed", 55, "pause", 1500),
                Map.of("text", "Mua 2 tặng 1 hôm nay!", "effect", "SCROLL_RIGHT", "speed", 55, "pause", 1500)
        ));
    }

    private Profile ensureUser(String email, String password, String fullName, String role) {
        SupabaseAdminClient.SupabaseUser sbUser = supabaseAdminClient.findUserByEmail(email)
                .orElseGet(() -> {
                    log.info("Creating Supabase user {} ({})", email, role);
                    return supabaseAdminClient.createUser(email, password, fullName, role);
                });
        if (!role.equalsIgnoreCase(sbUser.role())) {
            sbUser = supabaseAdminClient.updateUser(sbUser.id(), fullName, role);
        }
        return userService.syncLocalProfile(sbUser);
    }

    private void seedDevice(
            String uid,
            String type,
            String name,
            String location,
            UUID ownerId,
            List<Map<String, Object>> customPlaylist
    ) {
        Device device = deviceRepository.findByUid(uid).orElseGet(() -> {
            Instant now = Instant.now();
            Device d = new Device();
            d.setUid(uid);
            d.setType(type);
            d.setName(name);
            d.setLocation(location);
            d.setOwnerId(ownerId);
            d.setOnline(false);
            d.setCreatedAt(now);
            d.setUpdatedAt(now);
            log.info("Seeded demo device: {} ({})", uid, type);
            return deviceRepository.save(d);
        });

        deviceService.ensureDeviceDefaults(device);

        if ("led".equals(type) && customPlaylist != null) {
            ledContentRepository.findById(device.getId()).ifPresent(lc -> {
                if (lc.getVersion() == 1 && lc.getPlaylistJson().contains("Chào mừng đến cửa hàng")) {
                    lc.setPlaylistJson(objectMapper.writeValueAsString(customPlaylist));
                    lc.setUpdatedAt(Instant.now());
                    ledContentRepository.save(lc);
                }
            });
        }
    }

    private void publishInitialRetainedStates() {
        for (Device d : deviceRepository.findAll()) {
            if ("farm".equals(d.getType())) {
                farmSettingsRepository.findById(d.getId())
                        .ifPresent(s -> farmService.publishFarmConfig(d, s));
            } else if ("led".equals(d.getType())) {
                ledContentRepository.findById(d.getId())
                        .ifPresent(lc -> ledService.publishContent(d, lc));
            }
        }
    }

    private void printAccessUrls() {
        String lanIp = detectLanIp();
        log.info("============================================================");
        log.info("Lab3 IoT Server is READY!");
        log.info("  Local PC : http://localhost:{}", serverPort);
        if (lanIp != null) {
            log.info("  Phone LAN: http://{}:{}", lanIp, serverPort);
        }
        log.info("  MQTT     : {} (prefix: {})", props.mqtt().url(), props.mqtt().normalizedPrefix());
        log.info("============================================================");
    }

    private String detectLanIp() {
        try {
            Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
            while (interfaces.hasMoreElements()) {
                NetworkInterface iface = interfaces.nextElement();
                if (!iface.isUp() || iface.isLoopback() || iface.isVirtual()) {
                    continue;
                }
                Enumeration<InetAddress> addresses = iface.getInetAddresses();
                while (addresses.hasMoreElements()) {
                    InetAddress addr = addresses.nextElement();
                    if (addr instanceof Inet4Address && addr.isSiteLocalAddress()) {
                        return addr.getHostAddress();
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }
}
