package com.launcher;

import java.io.File;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import javafx.application.Application;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;
import javafx.scene.shape.SVGPath;
import javafx.stage.DirectoryChooser;
import javafx.stage.FileChooser;
import javafx.stage.Screen;
import javafx.stage.Stage;
import javafx.stage.StageStyle;

public class MinecraftLauncher extends Application {

    private static final String TERRACOTTA_RELEASES_URL = "https://github.com/burningtnt/Terracotta/releases";
    private static final String TERRACOTTA_DOC_URL = "https://burningtnt.github.io/Terracotta/";

    private static final String APP_NAME = "CWL · Create World Launcher";
    private static final String APP_VERSION = "v0.1.0-beta";

    private static final String ICON_PLAY = "M8 5v14l11-7z";
    private static final String ICON_DOWNLOAD = "M5 20h14v-2H5v2zM19 9h-4V3H9v6H5l7 7 7-7z";
    private static final String ICON_GLOBE = "M12 2C6.48 2 2 6.48 2 12s4.48 10 10 10 10-4.48 10-10S17.52 2 12 2zm-1 17.93c-3.95-.49-7-3.85-7-7.93 0-.62.08-1.21.21-1.79L9 15v1c0 1.1.9 2 2 2v1.93zm6.9-2.54c-.26-.81-1-1.39-1.9-1.39h-1v-3c0-.55-.45-1-1-1H8v-2h2c.55 0 1-.45 1-1V7h2c1.1 0 2-.9 2-2v-.41c2.93 1.19 5 4.06 5 7.41 0 2.08-.8 3.97-2.1 5.39z";
    private static final String ICON_SETTINGS = "M19.14 12.94c.04-.3.06-.61.06-.94 0-.32-.02-.64-.07-.94l2.03-1.58c.18-.14.23-.41.12-.61l-1.92-3.32c-.12-.22-.37-.29-.59-.22l-2.39.96c-.5-.38-1.03-.7-1.62-.94l-.36-2.54c-.04-.24-.24-.41-.48-.41h-3.84c-.24 0-.43.17-.47.41l-.36 2.54c-.59.24-1.13.57-1.62.94l-2.39-.96c-.22-.08-.47 0-.59.22L2.74 8.87c-.12.21-.08.47.12.61l2.03 1.58c-.05.3-.09.63-.09.94s.02.64.07.94l-2.03 1.58c-.18.14-.23.41-.12.61l1.92 3.32c.12.22.37.29.59.22l2.39-.96c.5.38 1.03.7 1.62.94l.36 2.54c.05.24.24.41.48.41h3.84c.24 0 .44-.17.47-.41l.36-2.54c.59-.24 1.13-.56 1.62-.94l2.39.96c.22.08.47 0 .59-.22l1.92-3.32c.12-.22.07-.47-.12-.61l-2.01-1.58zM12 15.6c-1.98 0-3.6-1.62-3.6-3.6s1.62-3.6 3.6-3.6 3.6 1.62 3.6 3.6-1.62 3.6-3.6 3.6z";
    private static final String ICON_REFRESH = "M17.65 6.35C16.2 4.9 14.21 4 12 4c-4.42 0-7.99 3.58-7.99 8s3.57 8 7.99 8c3.73 0 6.84-2.55 7.73-6h-2.08c-.82 2.33-3.04 4-5.65 4-3.31 0-6-2.69-6-6s2.69-6 6-6c1.66 0 3.14.69 4.22 1.78L13 11h7V4l-2.35 2.35z";
    private static final String ICON_FOLDER = "M10 4H4c-1.1 0-1.99.9-1.99 2L2 18c0 1.1.9 2 2 2h16c1.1 0 2-.9 2-2V8c0-1.1-.9-2-2-2h-8l-2-2z";
    private static final String ICON_TERMINAL = "M20 4H4c-1.1 0-2 .9-2 2v12c0 1.1.9 2 2 2h16c1.1 0 2-.9 2-2V6c0-1.1-.9-2-2-2zm0 14H4V8h16v10zm-2-1h-6v-2h6v2zM7.5 17l-1.41-1.41L8.67 13l-2.59-2.59L7.5 9l4 4-4 4z";

    private final Gson gson = new GsonBuilder().setPrettyPrinting().create();
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(2))
            .build();

    private double dragOffsetX, dragOffsetY;
    private double normalX, normalY, normalW, normalH;
    private boolean maximized = false;

    private String username = "Steve";
    private String uuid = "";
    private String accessToken = "0";
    private String maxMem = "2G";
    private boolean showSnapshots = false;
    private String customJavaPath = "";
    private String terracottaPath = "";

    private Path activeGameDir = Path.of(System.getProperty("user.home"), ".minecraft");
    private Path launcherDir = Path.of(System.getProperty("user.dir"));

    private StackPane root;
    private Rectangle rootClip;
    private HBox navBarRef;

    private Label statusLabel;
    private Label accountLabel;
    private Label avatarLetter;
    private Label overviewAccount;
    private Label overviewDir;
    private Label overviewMemory;
    private Label heroVersionLabel;
    private ProgressBar downloadProgress;

    private ComboBox<String> versionBox;
    private ComboBox<String> downloadVersionBox;
    private StackPane contentPane;

    private TextField usernameField;
    private TextField maxMemField;
    private TextField gameDirField;
    private TextField javaPathField;
    private CheckBox snapshotCheck;

    private Node launchView;
    private Node downloadView;
    private Node multiplayerView;
    private Node settingsView;

    private LauncherConfig config = new LauncherConfig();

    // ==================== 陶瓦状态 ====================
    private Process terracottaProcess;
    private ScheduledExecutorService terracottaPoller;
    private int terracottaPort = -1;
    private long lastTerracottaIndex = -1;
    private String currentRoomCode = "";
    private String currentConnectUrl = "";

    private Label tcStatusLabel;
    private Label tcRoomLabel;
    private Label tcUrlLabel;
    private Button tcStartBtn;
    private Button tcStopBtn;

    public static class LauncherConfig {
        public String username = "Steve";
        public String maxMem = "2G";
        public String gameDir = "";
        public boolean showSnapshots = false;
        public String customJavaPath = "";
        public String terracottaPath = "";
    }

    public static void main(String[] args) {
        launch();
    }

    @Override
    public void start(Stage stage) {
        applyAuroraWin11Theme();

        if (Runtime.version().feature() < 21) {
            Alert alert = new Alert(Alert.AlertType.WARNING,
                    "CWL 需要 Java 21 及以上版本运行，当前为 Java " + Runtime.version().feature(),
                    ButtonType.OK);
            alert.show();
        }

        resolveLauncherDir();
        loadConfig();

        stage.initStyle(StageStyle.TRANSPARENT);

        root = new StackPane();
        root.getStyleClass().add("win11-root");

        rootClip = new Rectangle();
        rootClip.setArcWidth(16);
        rootClip.setArcHeight(16);
        rootClip.widthProperty().bind(root.widthProperty());
        rootClip.heightProperty().bind(root.heightProperty());
        root.setClip(rootClip);

        statusLabel = new Label("就绪");
        statusLabel.getStyleClass().add("win11-status");
        statusLabel.setPadding(new Insets(8, 18, 10, 18));
        statusLabel.setMaxWidth(Double.MAX_VALUE);

        contentPane = new StackPane();
        VBox.setVgrow(contentPane, Priority.ALWAYS);

        launchView = createLaunchView();
        downloadView = createDownloadView();
        multiplayerView = createMultiplayerView();
        settingsView = createSettingsView();

        HBox titleBar = buildTitleBar(stage);
        HBox navBar = buildNavBar();

        VBox topBox = new VBox(titleBar, navBar);
        VBox layout = new VBox(topBox, contentPane, statusLabel);
        root.getChildren().add(layout);

        Scene scene = new Scene(root, 960, 620);
        scene.setFill(Color.TRANSPARENT);
        scene.getStylesheets().add(getWin11Css());

        stage.setScene(scene);
        stage.setMinWidth(820);
        stage.setMinHeight(560);
        stage.centerOnScreen();
        stage.show();

        switchView(launchView, firstNavButton(navBar));
        initGameDirAndVersions();
    }

    @Override
    public void stop() {
        saveConfig();
        stopTerracotta(false);
    }

    // ==================== 配置 ====================

    private void resolveLauncherDir() {
        try {
            launcherDir = Path.of(MinecraftLauncher.class.getProtectionDomain()
                    .getCodeSource().getLocation().toURI()).getParent();
        } catch (Exception ignored) {
            launcherDir = Path.of(System.getProperty("user.dir"));
        }
    }

    private void loadConfig() {
        Path cfg = launcherDir.resolve("config.json");
        if (Files.exists(cfg)) {
            try {
                LauncherConfig loaded = gson.fromJson(Files.readString(cfg), LauncherConfig.class);
                if (loaded != null) config = loaded;
            } catch (Exception ignored) {
                config = new LauncherConfig();
            }
        }

        if (config.username == null || config.username.isBlank()) config.username = "Steve";
        if (config.maxMem == null || config.maxMem.isBlank()) config.maxMem = "2G";

        username = config.username;
        maxMem = config.maxMem;
        showSnapshots = config.showSnapshots;
        customJavaPath = config.customJavaPath == null ? "" : config.customJavaPath;
        terracottaPath = config.terracottaPath == null ? "" : config.terracottaPath;

        if (config.gameDir != null && !config.gameDir.isBlank()) {
            activeGameDir = Path.of(config.gameDir);
        }
    }

    private void saveConfig() {
        config.username = username;
        config.maxMem = maxMem;
        config.gameDir = activeGameDir.toAbsolutePath().toString();
        config.showSnapshots = showSnapshots;
        config.customJavaPath = customJavaPath;
        config.terracottaPath = terracottaPath;

        try {
            Files.writeString(launcherDir.resolve("config.json"), gson.toJson(config));
        } catch (Exception ex) {
            statusLabel.setText("配置保存失败: " + ex.getMessage());
        }
    }

    private void initGameDirAndVersions() {
        if (gameDirField != null) {
            gameDirField.setText(activeGameDir.toAbsolutePath().toString());
        }
        refreshOverview();
        refreshVersionList();
    }

    private void refreshOverview() {
        String safeName = (username == null || username.isBlank()) ? "Steve" : username;

        if (overviewAccount != null) overviewAccount.setText(safeName + "（离线）");
        if (overviewDir != null) overviewDir.setText(activeGameDir.toAbsolutePath().toString());
        if (overviewMemory != null) overviewMemory.setText("-Xmx" + maxMem);
        if (accountLabel != null) accountLabel.setText(safeName + "（离线）");
        if (avatarLetter != null) {
            avatarLetter.setText(String.valueOf(safeName.charAt(0)).toUpperCase());
        }
    }

    // ==================== 标题栏 / 导航栏 ====================

    private HBox buildTitleBar(Stage stage) {
        HBox titleBar = new HBox(10);
        titleBar.setAlignment(Pos.CENTER_LEFT);
        titleBar.setPrefHeight(38);
        titleBar.setPadding(new Insets(0, 0, 0, 16));

        StackPane logo = new StackPane();
        logo.getStyleClass().add("logo-badge");
        Label logoText = new Label("CW");
        logoText.getStyleClass().add("logo-text");
        logo.getChildren().add(logoText);

        Label title = new Label(APP_NAME);
        title.getStyleClass().add("win11-title");

        Label badge = new Label(APP_VERSION);
        badge.getStyleClass().add("badge");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Button minBtn = windowButton("—", false);
        minBtn.setOnAction(e -> stage.setIconified(true));

        Button maxBtn = windowButton("□", false);
        maxBtn.setOnAction(e -> toggleMaximize(stage));

        Button closeBtn = windowButton("✕", true);
        closeBtn.setOnAction(e -> {
            saveConfig();
            stopTerracotta(false);
            Platform.exit();
        });

        titleBar.getChildren().addAll(logo, title, badge, spacer, minBtn, maxBtn, closeBtn);

        titleBar.setOnMousePressed(e -> {
            if (e.getClickCount() == 2) {
                toggleMaximize(stage);
                return;
            }
            dragOffsetX = e.getScreenX() - stage.getX();
            dragOffsetY = e.getScreenY() - stage.getY();
        });
        titleBar.setOnMouseDragged(e -> {
            if (maximized) return;
            stage.setX(e.getScreenX() - dragOffsetX);
            stage.setY(e.getScreenY() - dragOffsetY);
        });

        return titleBar;
    }

    private void toggleMaximize(Stage stage) {
        if (!maximized) {
            normalX = stage.getX();
            normalY = stage.getY();
            normalW = stage.getWidth();
            normalH = stage.getHeight();

            var vb = Screen.getPrimary().getVisualBounds();
            stage.setX(vb.getMinX());
            stage.setY(vb.getMinY());
            stage.setWidth(vb.getWidth());
            stage.setHeight(vb.getHeight());

            rootClip.setArcWidth(0);
            rootClip.setArcHeight(0);
            root.getStyleClass().add("win11-root-max");
            maximized = true;
        } else {
            stage.setX(normalX);
            stage.setY(normalY);
            stage.setWidth(normalW);
            stage.setHeight(normalH);

            rootClip.setArcWidth(16);
            rootClip.setArcHeight(16);
            root.getStyleClass().remove("win11-root-max");
            maximized = false;
        }
    }

    private HBox buildNavBar() {
        HBox navBar = new HBox(6);
        navBar.setAlignment(Pos.CENTER_LEFT);
        navBar.setPrefHeight(48);
        navBar.setPadding(new Insets(0, 18, 0, 18));
        navBar.getStyleClass().add("nav-bar");
        navBarRef = navBar;

        Button launchTab = navButton("启动", ICON_PLAY);
        Button downloadTab = navButton("下载", ICON_DOWNLOAD);
        Button multiplayerTab = navButton("联机", ICON_GLOBE);
        Button settingsTab = navButton("设置", ICON_SETTINGS);

        launchTab.setOnAction(e -> switchView(launchView, launchTab));
        downloadTab.setOnAction(e -> switchView(downloadView, downloadTab));
        multiplayerTab.setOnAction(e -> switchView(multiplayerView, multiplayerTab));
        settingsTab.setOnAction(e -> switchView(settingsView, settingsTab));

        navBar.getChildren().addAll(launchTab, downloadTab, multiplayerTab, settingsTab);
        return navBar;
    }

    private Button navButton(String text, String iconPath) {
        Button btn = new Button(text);
        btn.setGraphic(icon(iconPath, 16, "#444444"));
        btn.setGraphicTextGap(8);
        btn.getStyleClass().add("nav-btn");
        btn.setFocusTraversable(false);
        return btn;
    }

    private Button firstNavButton(HBox navBar) {
        return (Button) navBar.getChildren().get(0);
    }

    private void switchView(Node view, Button activeBtn) {
        contentPane.getChildren().setAll(view);
        if (activeBtn.getParent() instanceof HBox navBar) {
            for (Node n : navBar.getChildren()) {
                n.getStyleClass().remove("nav-btn-active");
            }
        }
        activeBtn.getStyleClass().add("nav-btn-active");
    }

    private void switchToTab(int index) {
        if (navBarRef == null) return;
        if (index < 0 || index >= navBarRef.getChildren().size()) return;
        Node n = navBarRef.getChildren().get(index);
        if (n instanceof Button b) b.fire();
    }

    // ==================== 启动页 ====================

    private Node createLaunchView() {
        HBox layout = new HBox(18);
        layout.setPadding(new Insets(18, 22, 18, 22));

        VBox left = new VBox(14);
        left.setPrefWidth(400);
        left.setMinWidth(380);

        StackPane hero = new StackPane();
        hero.setPrefHeight(180);
        hero.setMinHeight(180);
        hero.getStyleClass().add("hero-banner");

        Region block1 = decoBlock(74, 74, -22, -18, Pos.TOP_RIGHT, 0.10);
        Region block2 = decoBlock(52, 52, 20, 20, Pos.BOTTOM_RIGHT, 0.08);
        Region block3 = decoBlock(40, 40, 10, -8, Pos.BOTTOM_LEFT, 0.07);
        hero.getChildren().addAll(block1, block2, block3);

        Path bgPath = launcherDir.resolve("background.png");
        if (Files.exists(bgPath)) {
            try {
                ImageView bg = new ImageView(new Image(bgPath.toUri().toString()));
                bg.setPreserveRatio(false);
                bg.setFitWidth(400);
                bg.setFitHeight(180);
                bg.setOpacity(0.55);
                Rectangle heroClip = new Rectangle(400, 180);
                heroClip.setArcWidth(20);
                heroClip.setArcHeight(20);
                bg.setClip(heroClip);
                hero.getChildren().add(0, bg);
            } catch (Exception ignored) {
            }
        }

        VBox heroText = new VBox(6);
        heroText.setAlignment(Pos.BOTTOM_LEFT);
        heroText.setPadding(new Insets(18));

        Label heroSub = new Label("CWL · JAVA EDITION");
        heroSub.getStyleClass().add("hero-sub");

        Label heroTitle = new Label("Create World");
        heroTitle.getStyleClass().add("hero-title");

        HBox heroBadges = new HBox(8);
        heroVersionLabel = new Label("1.21.4");
        heroVersionLabel.getStyleClass().add("hero-badge");
        Label heroBadge2 = new Label("BMCLAPI 加速");
        heroBadge2.getStyleClass().add("hero-badge-soft");
        heroBadges.getChildren().addAll(heroVersionLabel, heroBadge2);

        heroText.getChildren().addAll(heroSub, heroTitle, heroBadges);
        hero.getChildren().add(heroText);

        VBox accountCard = card();
        HBox accountRow = new HBox(12);
        accountRow.setAlignment(Pos.CENTER_LEFT);

        StackPane avatar = new StackPane();
        avatar.getStyleClass().add("avatar");
        String safeName = (username == null || username.isBlank()) ? "Steve" : username;
        avatarLetter = new Label(String.valueOf(safeName.charAt(0)).toUpperCase());
        avatarLetter.getStyleClass().add("avatar-letter");
        avatar.getChildren().add(avatarLetter);

        VBox accountInfo = new VBox(3);
        Label accTitle = new Label("当前账号");
        accTitle.getStyleClass().add("card-label");
        accountLabel = new Label(safeName + "（离线）");
        accountLabel.getStyleClass().add("account-name");
        accountInfo.getChildren().addAll(accTitle, accountLabel);

        Region accSpacer = new Region();
        HBox.setHgrow(accSpacer, Priority.ALWAYS);

        Label modeBadge = new Label("离线模式");
        modeBadge.getStyleClass().add("badge");

        accountRow.getChildren().addAll(avatar, accountInfo, accSpacer, modeBadge);
        accountCard.getChildren().add(accountRow);

        VBox versionCard = card();
        Label versionLabel = new Label("游戏版本");
        versionLabel.getStyleClass().add("card-label");

        versionBox = new ComboBox<>();
        versionBox.getItems().addAll("1.21.4", "1.20.1");
        versionBox.getSelectionModel().selectFirst();
        versionBox.getStyleClass().add("win11-combo");
        versionBox.setMaxWidth(Double.MAX_VALUE);
        versionBox.setOnAction(e -> {
            String v = versionBox.getValue();
            if (v != null && heroVersionLabel != null) {
                heroVersionLabel.setText(v);
            }
        });
        HBox.setHgrow(versionBox, Priority.ALWAYS);

        Button refreshBtn = new Button();
        refreshBtn.setGraphic(icon(ICON_REFRESH, 16, "#444444"));
        refreshBtn.getStyleClass().add("icon-button");
        refreshBtn.setOnAction(e -> refreshVersionList());

        HBox versionRow = new HBox(8, versionBox, refreshBtn);
        versionRow.setAlignment(Pos.CENTER);

        versionCard.getChildren().addAll(versionLabel, versionRow);

        Button launchBtn = new Button("启动游戏");
        launchBtn.setGraphic(icon(ICON_PLAY, 18, "#FFFFFF"));
        launchBtn.setGraphicTextGap(10);
        launchBtn.getStyleClass().add("win11-primary-large");
        launchBtn.setMaxWidth(Double.MAX_VALUE);
        launchBtn.setPrefHeight(52);
        launchBtn.setOnAction(e -> {
            String v = versionBox.getValue();
            if (v == null || v.isBlank()) {
                statusLabel.setText("请先选择版本");
                return;
            }
            launchGame(launchBtn, v);
        });

        left.getChildren().addAll(hero, accountCard, versionCard, launchBtn);

        VBox right = new VBox(14);
        HBox.setHgrow(right, Priority.ALWAYS);

        VBox overviewCard = card();
        Label ovTitle = new Label("运行概览");
        ovTitle.getStyleClass().add("mod-title");

        overviewAccount = new Label(username + "（离线）");
        overviewDir = new Label(activeGameDir.toAbsolutePath().toString());
        overviewMemory = new Label("-Xmx" + maxMem);

        overviewCard.getChildren().addAll(
                ovTitle,
                infoRow("账号", overviewAccount),
                infoRow("游戏目录", overviewDir),
                infoRow("内存分配", overviewMemory),
                infoRow("Java", new Label("自动探测（可在设置中指定）"))
        );

        VBox mpCard = card();
        Label mpTitle = new Label("联机快捷入口");
        mpTitle.getStyleClass().add("mod-title");

        Label mpDesc = new Label("陶瓦联机（Terracotta）：本地 HTTP API 自动同步房间码与直连地址，无需公网 IP。");
        mpDesc.getStyleClass().add("mod-desc");
        mpDesc.setWrapText(true);

        HBox mpBadges = new HBox(8);
        Label b1 = new Label("Terracotta");
        b1.getStyleClass().add("badge");
        Label b2 = new Label("房主 / 好友");
        b2.getStyleClass().add("badge-green");
        Label b3 = new Label("本地 API");
        b3.getStyleClass().add("badge-orange");
        mpBadges.getChildren().addAll(b1, b2, b3);

        Button goMpBtn = new Button("前往联机页面");
        goMpBtn.setGraphic(icon(ICON_GLOBE, 15, "#0067C0"));
        goMpBtn.setGraphicTextGap(8);
        goMpBtn.getStyleClass().add("win11-secondary");
        goMpBtn.setMaxWidth(Double.MAX_VALUE);
        goMpBtn.setOnAction(e -> switchToTab(2));

        mpCard.getChildren().addAll(mpTitle, mpDesc, mpBadges, goMpBtn);

        VBox logCard = card();
        Label logTitle = new Label("日志与排错");
        logTitle.getStyleClass().add("mod-title");

        Label logDesc = new Label(
                "启动参数通过 @argfile 传递，避免 Windows 命令行超长。\n" +
                "游戏日志写入：\n" +
                activeGameDir.resolve("logs") + "\\custom-launcher-<版本>.log"
        );
        logDesc.getStyleClass().add("mod-desc");
        logDesc.setWrapText(true);

        Button openLogBtn = new Button("打开日志目录");
        openLogBtn.setGraphic(icon(ICON_TERMINAL, 15, "#444444"));
        openLogBtn.setGraphicTextGap(8);
        openLogBtn.getStyleClass().add("win11-secondary");
        openLogBtn.setMaxWidth(Double.MAX_VALUE);
        openLogBtn.setOnAction(e -> openLogFolder());

        logCard.getChildren().addAll(logTitle, logDesc, openLogBtn);

        right.getChildren().addAll(overviewCard, mpCard, logCard);

        layout.getChildren().addAll(left, right);

        ScrollPane scroll = new ScrollPane(layout);
        scroll.setFitToWidth(true);
        scroll.setFitToHeight(true);
        scroll.setStyle("-fx-background-color: transparent; -fx-background: transparent;");
        return scroll;
    }

    private void openLogFolder() {
        try {
            Path logDir = activeGameDir.resolve("logs");
            Files.createDirectories(logDir);
            getHostServices().showDocument(logDir.toUri().toString());
        } catch (Exception ex) {
            statusLabel.setText("打开日志目录失败: " + ex.getMessage());
        }
    }

    private Region decoBlock(double w, double h, double tx, double ty, Pos pos, double opacity) {
        Region r = new Region();
        r.setPrefSize(w, h);
        r.setMinSize(w, h);
        r.setMaxSize(w, h);
        r.setStyle("-fx-background-color: rgba(255,255,255," + opacity + "); -fx-background-radius: 8;");
        r.setTranslateX(tx);
        r.setTranslateY(ty);
        StackPane.setAlignment(r, pos);
        return r;
    }

    private HBox infoRow(String label, Label value) {
        Label l = new Label(label);
        l.getStyleClass().add("form-label");
        l.setMinWidth(72);
        value.getStyleClass().add("info-value");
        value.setWrapText(true);
        HBox row = new HBox(8, l, value);
        row.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(value, Priority.ALWAYS);
        return row;
    }

    // ==================== 下载页 ====================

    private Node createDownloadView() {
        HBox layout = new HBox(18);
        layout.setPadding(new Insets(18, 22, 18, 22));

        VBox left = new VBox(14);
        left.setPrefWidth(430);

        VBox card = card();
        Label title = new Label("下载游戏核心");
        title.getStyleClass().add("mod-title");

        Label desc = new Label("BMCLAPI 镜像并发下载原版资源、依赖库与 Natives；Fabric 会自动合并版本 JSON。");
        desc.getStyleClass().add("mod-desc");
        desc.setWrapText(true);

        downloadVersionBox = new ComboBox<>();
        downloadVersionBox.getItems().addAll("1.21.4", "1.20.1");
        downloadVersionBox.getSelectionModel().selectFirst();
        downloadVersionBox.getStyleClass().add("win11-combo");
        downloadVersionBox.setMaxWidth(Double.MAX_VALUE);

        downloadProgress = new ProgressBar(0);
        downloadProgress.getStyleClass().add("progress-bar-win11");
        downloadProgress.setMaxWidth(Double.MAX_VALUE);
        downloadProgress.setVisible(false);

        HBox buttons = new HBox(10);
        Button dlBtn = new Button("下载原版核心");
        dlBtn.setGraphic(icon(ICON_DOWNLOAD, 15, "#FFFFFF"));
        dlBtn.setGraphicTextGap(8);
        dlBtn.getStyleClass().add("win11-primary");
        dlBtn.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(dlBtn, Priority.ALWAYS);
        dlBtn.setOnAction(e -> {
            String v = downloadVersionBox.getValue();
            if (v != null) downloadGame(v);
        });

        Button fabricBtn = new Button("安装 Fabric");
        fabricBtn.setGraphic(icon(ICON_SETTINGS, 15, "#1A1A1A"));
        fabricBtn.setGraphicTextGap(8);
        fabricBtn.getStyleClass().add("win11-secondary");
        fabricBtn.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(fabricBtn, Priority.ALWAYS);
        fabricBtn.setOnAction(e -> {
            String v = downloadVersionBox.getValue();
            if (v != null) downloadFabric(v);
        });

        buttons.getChildren().addAll(dlBtn, fabricBtn);
        card.getChildren().addAll(title, desc, downloadVersionBox, downloadProgress, buttons);

        left.getChildren().add(card);

        VBox right = new VBox(14);
        HBox.setHgrow(right, Priority.ALWAYS);

        VBox tips = card();
        Label tipsTitle = new Label("下载说明");
        tipsTitle.getStyleClass().add("mod-title");
        Label tipsDesc = new Label(
                "• 原版核心会下载 client.jar、libraries、assets 与 Natives。\n" +
                "• Fabric 安装会生成 fabric-loader-<loader>-<mc> 版本。\n" +
                "• 下载失败会自动重试 3 次，并通过 SHA1 校验。\n" +
                "• 国内网络建议保持 BMCLAPI 镜像，无需额外配置。"
        );
        tipsDesc.getStyleClass().add("mod-desc");
        tipsDesc.setWrapText(true);
        tips.getChildren().addAll(tipsTitle, tipsDesc);

        right.getChildren().add(tips);
        layout.getChildren().addAll(left, right);
        return layout;
    }

    // ==================== 联机页（陶瓦） ====================

    private Node createMultiplayerView() {
        HBox layout = new HBox(16);
        layout.setPadding(new Insets(18, 22, 18, 22));

        // 左卡片：控制与状态
        VBox leftCard = card();
        leftCard.setPrefWidth(460);
        HBox.setHgrow(leftCard, Priority.ALWAYS);

        HBox head = new HBox(8);
        head.setAlignment(Pos.CENTER_LEFT);
        Label tcTitle = new Label("陶瓦联机 · Terracotta");
        tcTitle.getStyleClass().add("mod-title");
        Label tcBadge = new Label("AGPL-3.0");
        tcBadge.getStyleClass().add("badge-orange");
        head.getChildren().addAll(tcTitle, tcBadge);

        Label tcAuthor = new Label("作者：burningtnt（GitHub: burningtnt/Terracotta）");
        tcAuthor.getStyleClass().add("mod-author");

        Label tcDesc = new Label(
                "基于 EasyTier 的 Minecraft 联机工具。\n" +
                "房主先进入游戏存档并「对局域网开放」，再在陶瓦中创建房间；\n" +
                "好友输入房间码加入后，在多人游戏里直连本页显示的地址。");
        tcDesc.getStyleClass().add("mod-desc");
        tcDesc.setWrapText(true);

        HBox badges = new HBox(8);
        Label b1 = new Label("本地 HTTP API");
        b1.getStyleClass().add("badge");
        Label b2 = new Label("无需公网 IP");
        b2.getStyleClass().add("badge-green");
        Label b3 = new Label("自动同步状态");
        b3.getStyleClass().add("badge-orange");
        badges.getChildren().addAll(b1, b2, b3);

        tcStatusLabel = new Label("未启动");
        tcStatusLabel.getStyleClass().add("mod-desc");
        tcStatusLabel.setWrapText(true);

        HBox btnRow = new HBox(10);
        tcStartBtn = new Button("启动陶瓦联机");
        tcStartBtn.setGraphic(icon(ICON_PLAY, 15, "#FFFFFF"));
        tcStartBtn.setGraphicTextGap(8);
        tcStartBtn.getStyleClass().add("win11-primary");
        tcStartBtn.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(tcStartBtn, Priority.ALWAYS);
        tcStartBtn.setOnAction(e -> startTerracotta());

        tcStopBtn = new Button("停止");
        tcStopBtn.getStyleClass().add("win11-secondary");
        tcStopBtn.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(tcStopBtn, Priority.ALWAYS);
        tcStopBtn.setDisable(true);
        tcStopBtn.setOnAction(e -> stopTerracotta(true));

        btnRow.getChildren().addAll(tcStartBtn, tcStopBtn);

        HBox linkRow = new HBox(10);
        Button pickBtn = new Button("选择 terracotta.exe");
        pickBtn.setGraphic(icon(ICON_FOLDER, 15, "#444444"));
        pickBtn.setGraphicTextGap(8);
        pickBtn.getStyleClass().add("win11-secondary");
        pickBtn.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(pickBtn, Priority.ALWAYS);
        pickBtn.setOnAction(e -> pickTerracottaExe());

        Button releaseBtn = new Button("打开发布页");
        releaseBtn.setGraphic(icon(ICON_GLOBE, 15, "#0067C0"));
        releaseBtn.setGraphicTextGap(8);
        releaseBtn.getStyleClass().add("win11-secondary");
        releaseBtn.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(releaseBtn, Priority.ALWAYS);
        releaseBtn.setOnAction(e -> getHostServices().showDocument(TERRACOTTA_RELEASES_URL));

        Button docBtn = new Button("文档");
        docBtn.getStyleClass().add("win11-secondary");
        docBtn.setOnAction(e -> getHostServices().showDocument(TERRACOTTA_DOC_URL));

        linkRow.getChildren().addAll(pickBtn, releaseBtn, docBtn);

        leftCard.getChildren().addAll(head, tcAuthor, tcDesc, badges, tcStatusLabel, btnRow, linkRow);

        // 右卡片：房间码与直连地址
        VBox rightCard = card();
        HBox.setHgrow(rightCard, Priority.ALWAYS);

        Label infoTitle = new Label("房间信息");
        infoTitle.getStyleClass().add("mod-title");

        Label roomHint = new Label("房间码（房主发给好友）");
        roomHint.getStyleClass().add("card-label");

        tcRoomLabel = new Label("—");
        tcRoomLabel.setStyle("-fx-font-size: 24px; -fx-font-weight: 800; -fx-text-fill: #0067C0;");

        Button copyRoomBtn = new Button("复制房间码");
        copyRoomBtn.getStyleClass().add("win11-secondary");
        copyRoomBtn.setMaxWidth(Double.MAX_VALUE);
        copyRoomBtn.setOnAction(e -> copyText(tcRoomLabel.getText(), "房间码"));

        Label urlHint = new Label("直连地址（好友加入后在多人游戏里直连）");
        urlHint.getStyleClass().add("card-label");

        tcUrlLabel = new Label("—");
        tcUrlLabel.setStyle("-fx-font-size: 18px; -fx-font-weight: 700; -fx-text-fill: #137333;");
        tcUrlLabel.setWrapText(true);

        Button copyUrlBtn = new Button("复制直连地址");
        copyUrlBtn.getStyleClass().add("win11-secondary");
        copyUrlBtn.setMaxWidth(Double.MAX_VALUE);
        copyUrlBtn.setOnAction(e -> copyText(tcUrlLabel.getText(), "直连地址"));

        Label tip = new Label(
                "说明：\n" +
                "1. 首次使用请把 terracotta.exe 放在启动器目录或 terracotta/ 目录，或点击“选择 terracotta.exe”。\n" +
                "2. 房主：启动联机 -> 进入游戏存档 -> 对局域网开放 -> 在陶瓦窗口创建房间。\n" +
                "3. 好友：在陶瓦窗口输入房间码加入 -> 本页显示直连地址 -> 游戏内多人模式直连。\n" +
                "4. 若未自动识别，查看启动器目录 logs/terracotta.log。"
        );
        tip.getStyleClass().add("mod-desc");
        tip.setWrapText(true);

        rightCard.getChildren().addAll(
                infoTitle,
                roomHint, tcRoomLabel, copyRoomBtn,
                urlHint, tcUrlLabel, copyUrlBtn,
                tip
        );

        layout.getChildren().addAll(leftCard, rightCard);

        VBox wrapper = new VBox(12);
        wrapper.setPadding(new Insets(0));
        wrapper.getChildren().add(layout);

        Label footer = new Label("联机功能由 Terracotta（陶瓦联机）提供，作者 burningtnt，遵循 AGPL-3.0 许可。");
        footer.getStyleClass().add("win11-status");
        footer.setPadding(new Insets(0, 22, 14, 22));

        wrapper.getChildren().add(footer);
        return wrapper;
    }

    private void copyText(String text, String label) {
        if (text == null || text.isBlank() || "—".equals(text.trim())) {
            statusLabel.setText("没有可复制的" + label);
            return;
        }
        ClipboardContent content = new ClipboardContent();
        content.putString(text.trim());
        Clipboard.getSystemClipboard().setContent(content);
        statusLabel.setText("已复制" + label + "：" + text.trim());
    }

    private void pickTerracottaExe() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("选择 terracotta.exe");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Terracotta", "*.exe", "*"));
        File file = chooser.showOpenDialog(root.getScene().getWindow());
        if (file != null) {
            terracottaPath = file.getAbsolutePath();
            saveConfig();
            if (tcStatusLabel != null) tcStatusLabel.setText("已选择：" + file.getAbsolutePath());
        }
    }

    private Path resolveTerracottaExe() {
    String exeName = System.getProperty("os.name").toLowerCase().contains("win")
            ? "terracotta.exe" : "terracotta";

    if (terracottaPath != null && !terracottaPath.isBlank()) {
        Path p = Path.of(terracottaPath);
        if (Files.isRegularFile(p)) return p;
    }

    List<Path> bases = new ArrayList<>();
    bases.add(launcherDir);
    if (launcherDir.getFileName() != null
            && launcherDir.getFileName().toString().equalsIgnoreCase("target")) {
        bases.add(launcherDir.getParent()); // Maven 运行时回退到项目根目录
    }
    bases.add(Path.of(System.getProperty("user.dir")));

    for (Path base : bases) {
        if (base == null) continue;
        Path[] candidates = {
                base.resolve("terracotta").resolve(exeName),
                base.resolve(exeName),
                base.resolve("Terracotta").resolve(exeName),
                base.resolve("Terracotta").resolve("terracotta.exe")
        };
        for (Path p : candidates) {
            if (Files.isRegularFile(p)) return p;
        }
    }
    return null;
}

    private void startTerracotta() {
        Path exe = resolveTerracottaExe();
        if (exe == null) {
            if (tcStatusLabel != null) {
                tcStatusLabel.setText("未找到 terracotta.exe，请点击“选择 terracotta.exe”或放到启动器目录");
            }
            return;
        }

        if (terracottaProcess != null && terracottaProcess.isAlive()) {
            if (tcStatusLabel != null) tcStatusLabel.setText("陶瓦已在运行");
            return;
        }

        stopTerracotta(false);
        if (tcStartBtn != null) tcStartBtn.setDisable(true);
        if (tcStopBtn != null) tcStopBtn.setDisable(true);
        if (tcStatusLabel != null) tcStatusLabel.setText("正在启动陶瓦联机...");
        if (tcRoomLabel != null) tcRoomLabel.setText("—");
        if (tcUrlLabel != null) tcUrlLabel.setText("—");
        currentRoomCode = "";
        currentConnectUrl = "";
        lastTerracottaIndex = -1;
        terracottaPort = -1;

        new Thread(() -> {
            try {
                Path portFile = launcherDir.resolve("terracotta-port.json");
                Files.deleteIfExists(portFile);

                Path logDir = launcherDir.resolve("logs");
                Files.createDirectories(logDir);
                Path tcLog = logDir.resolve("terracotta.log");

                ProcessBuilder pb = new ProcessBuilder(
                        exe.toAbsolutePath().toString(),
                        "--hmcl",
                        portFile.toAbsolutePath().toString()
                );
                pb.directory(launcherDir.toFile());
                pb.redirectErrorStream(true);
                pb.redirectOutput(ProcessBuilder.Redirect.to(tcLog.toFile()));

                terracottaProcess = pb.start();

                int port = -1;
                long deadline = System.currentTimeMillis() + 8000;
                while (System.currentTimeMillis() < deadline) {
                    if (!terracottaProcess.isAlive()) break;
                    if (Files.exists(portFile)) {
                        port = parsePortFile(portFile);
                        if (port > 0) break;
                    }
                    Thread.sleep(200);
                }

                if (port <= 0) {
                    stopTerracotta(false);
                    Platform.runLater(() -> {
                        if (tcStartBtn != null) tcStartBtn.setDisable(false);
                        if (tcStopBtn != null) tcStopBtn.setDisable(true);
                        if (tcStatusLabel != null) {
                            tcStatusLabel.setText("启动失败：未读取到端口文件（查看 logs/terracotta.log）");
                        }
                    });
                    return;
                }

                terracottaPort = port;
                Platform.runLater(() -> {
                    if (tcStartBtn != null) tcStartBtn.setDisable(true);
                    if (tcStopBtn != null) tcStopBtn.setDisable(false);
                    if (tcStatusLabel != null) tcStatusLabel.setText("服务已启动，正在同步状态...");
                });

                startTerracottaPolling(port);
            } catch (Exception ex) {
                stopTerracotta(false);
                Platform.runLater(() -> {
                    if (tcStartBtn != null) tcStartBtn.setDisable(false);
                    if (tcStopBtn != null) tcStopBtn.setDisable(true);
                    if (tcStatusLabel != null) tcStatusLabel.setText("启动失败：" + ex.getMessage());
                });
            }
        }).start();
    }

    private void startTerracottaPolling(int port) {
        if (terracottaPoller != null) terracottaPoller.shutdownNow();
        terracottaPoller = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "terracotta-poll");
            t.setDaemon(true);
            return t;
        });

        terracottaPoller.scheduleWithFixedDelay(() -> {
            try {
                if (terracottaProcess != null && !terracottaProcess.isAlive()) {
                    Platform.runLater(() -> {
                        if (tcStatusLabel != null) tcStatusLabel.setText("陶瓦进程已退出");
                        if (tcStartBtn != null) tcStartBtn.setDisable(false);
                        if (tcStopBtn != null) tcStopBtn.setDisable(true);
                    });
                    return;
                }

                HttpRequest req = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/state"))
                        .timeout(Duration.ofSeconds(2))
                        .GET()
                        .build();
                HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
                if (resp.statusCode() == 200) {
                    JsonObject obj = JsonParser.parseString(resp.body()).getAsJsonObject();
                    long idx = obj.has("index") ? obj.get("index").getAsLong() : -1;
                    if (idx >= 0 && idx <= lastTerracottaIndex) return;
                    lastTerracottaIndex = Math.max(lastTerracottaIndex, idx);

                    String state = getJsonString(obj, "state");
                    String room = getJsonString(obj, "room");
                    String url = getJsonString(obj, "url");

                    Platform.runLater(() -> applyTerracottaState(state, room, url));
                }
            } catch (Exception ignored) {
            }
        }, 0, 500, TimeUnit.MILLISECONDS);
    }

    private void applyTerracottaState(String state, String room, String url) {
        if (room != null && !room.isBlank()) {
            currentRoomCode = room;
            if (tcRoomLabel != null) tcRoomLabel.setText(room);
        }
        if (url != null && !url.isBlank()) {
            currentConnectUrl = url;
            if (tcUrlLabel != null) tcUrlLabel.setText(url);
        }
        if (tcStatusLabel == null) return;

        switch (state == null ? "" : state) {
            case "waiting" -> tcStatusLabel.setText("等待操作：请在陶瓦窗口中创建或加入房间");
            case "host-scanning" -> tcStatusLabel.setText("请先进入游戏存档，并「对局域网开放」");
            case "host-starting" -> tcStatusLabel.setText(
                    "正在创建房间…" + (room != null && !room.isBlank() ? " 房间码：" + room : ""));
            case "host-ok" -> tcStatusLabel.setText("房间已创建，把房间码发给好友");
            case "guest-connecting", "guest-starting" -> tcStatusLabel.setText("正在连接房间…");
            case "guest-ok" -> tcStatusLabel.setText(
                    "已加入房间，游戏内多人模式直连：" + (url != null && !url.isBlank() ? url : "127.0.0.1"));
            default -> tcStatusLabel.setText("状态：" + state);
        }
    }

    private int parsePortFile(Path portFile) {
        try {
            String content = Files.readString(portFile).trim();
            if (content.isEmpty()) return -1;
            try {
                JsonObject obj = JsonParser.parseString(content).getAsJsonObject();
                if (obj.has("port")) return obj.get("port").getAsInt();
            } catch (Exception ignored) {
            }
            Matcher m = Pattern.compile("(\\d{2,5})").matcher(content);
            if (m.find()) return Integer.parseInt(m.group(1));
        } catch (Exception ignored) {
        }
        return -1;
    }

    private static String getJsonString(JsonObject obj, String key) {
        if (!obj.has(key) || obj.get(key).isJsonNull()) return "";
        try {
            return obj.get(key).getAsString();
        } catch (Exception e) {
            return "";
        }
    }

    private void stopTerracotta(boolean updateUi) {
        if (terracottaPoller != null) {
            terracottaPoller.shutdownNow();
            terracottaPoller = null;
        }
        if (terracottaProcess != null && terracottaProcess.isAlive()) {
            terracottaProcess.destroy();
            try {
                terracottaProcess.waitFor(2, TimeUnit.SECONDS);
            } catch (Exception ignored) {
            }
            if (terracottaProcess.isAlive()) terracottaProcess.destroyForcibly();
        }
        terracottaProcess = null;
        terracottaPort = -1;
        lastTerracottaIndex = -1;

        if (updateUi) {
            if (tcStatusLabel != null) tcStatusLabel.setText("已停止");
            if (tcStartBtn != null) tcStartBtn.setDisable(false);
            if (tcStopBtn != null) tcStopBtn.setDisable(true);
            if (tcRoomLabel != null) tcRoomLabel.setText("—");
            if (tcUrlLabel != null) tcUrlLabel.setText("—");
        }
    }

    // ==================== 设置页 ====================

    private Node createSettingsView() {
        HBox layout = new HBox(18);
        layout.setPadding(new Insets(18, 22, 18, 22));

        VBox left = new VBox(14);
        left.setPrefWidth(470);

        VBox formCard = card();
        Label title = new Label("账号与启动设置");
        title.getStyleClass().add("mod-title");

        usernameField = new TextField(username);
        usernameField.getStyleClass().add("text-field-win11");
        usernameField.setPromptText("离线玩家名");

        maxMemField = new TextField(maxMem);
        maxMemField.getStyleClass().add("text-field-win11");
        maxMemField.setPromptText("例如 2G / 4G");

        javaPathField = new TextField(customJavaPath);
        javaPathField.getStyleClass().add("text-field-win11");
        javaPathField.setPromptText("留空则自动探测本机 JDK");

        gameDirField = new TextField(activeGameDir.toAbsolutePath().toString());
        gameDirField.getStyleClass().add("text-field-win11");

        Button browseBtn = new Button();
        browseBtn.setGraphic(icon(ICON_FOLDER, 15, "#444444"));
        browseBtn.getStyleClass().add("icon-button");
        browseBtn.setOnAction(e -> {
            DirectoryChooser chooser = new DirectoryChooser();
            chooser.setTitle("选择游戏目录");
            File dir = chooser.showDialog(root.getScene().getWindow());
            if (dir != null) gameDirField.setText(dir.getAbsolutePath());
        });

        Button defaultDirBtn = new Button("默认");
        defaultDirBtn.getStyleClass().add("win11-secondary");
        defaultDirBtn.setOnAction(e -> gameDirField.setText(
                Path.of(System.getProperty("user.home"), ".minecraft").toString()));

        HBox gameDirRow = new HBox(8, gameDirField, browseBtn, defaultDirBtn);
        gameDirRow.setAlignment(Pos.CENTER);
        HBox.setHgrow(gameDirField, Priority.ALWAYS);

        snapshotCheck = new CheckBox("显示快照版本（Snapshot）");
        snapshotCheck.getStyleClass().add("check-box-win11");
        snapshotCheck.setSelected(showSnapshots);

        Button saveBtn = new Button("保存设置");
        saveBtn.getStyleClass().add("win11-primary");
        saveBtn.setMaxWidth(Double.MAX_VALUE);
        saveBtn.setOnAction(e -> {
            username = usernameField.getText().trim();
            if (username.isEmpty()) username = "Steve";

            maxMem = maxMemField.getText().trim();
            if (maxMem.isEmpty()) maxMem = "2G";

            customJavaPath = javaPathField.getText().trim();
            showSnapshots = snapshotCheck.isSelected();

            String dirText = gameDirField.getText().trim();
            if (dirText.isEmpty()) {
                activeGameDir = Path.of(System.getProperty("user.home"), ".minecraft");
            } else {
                activeGameDir = Path.of(dirText).toAbsolutePath().normalize();
            }
            gameDirField.setText(activeGameDir.toString());

            uuid = "";
            accessToken = "0";
            refreshOverview();

            saveConfig();
            refreshVersionList();
            statusLabel.setText("设置已保存");
        });

        formCard.getChildren().addAll(
                title,
                formRow("离线玩家名", usernameField),
                formRow("最大内存 (-Xmx)", maxMemField),
                formRow("自定义 Java 路径", javaPathField),
                formRow("游戏目录", gameDirRow),
                snapshotCheck,
                saveBtn
        );

        left.getChildren().add(formCard);

        VBox right = new VBox(14);
        HBox.setHgrow(right, Priority.ALWAYS);

        VBox envCard = card();
        Label envTitle = new Label("关于 CWL");
        envTitle.getStyleClass().add("mod-title");
        Label envInfo = new Label(
                APP_NAME + " " + APP_VERSION + "\n" +
                "当前启动器 JVM: Java " + System.getProperty("java.version") + "\n" +
                "java.home: " + System.getProperty("java.home") + "\n" +
                "启动器目录: " + launcherDir + "\n\n" +
                "免责提醒：本启动器推荐使用 Java 21 及以上版本运行。\n" +
                "陶瓦联机由 Terracotta（作者 burningtnt）提供，遵循 AGPL-3.0。"
        );
        envInfo.getStyleClass().add("mod-desc");
        envInfo.setWrapText(true);
        envCard.getChildren().addAll(envTitle, envInfo);

        right.getChildren().add(envCard);
        layout.getChildren().addAll(left, right);
        return layout;
    }

    private HBox formRow(String labelText, Node input) {
        Label label = new Label(labelText);
        label.getStyleClass().add("form-label");
        label.setMinWidth(130);
        HBox row = new HBox(10, label, input);
        row.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(input, Priority.ALWAYS);
        return row;
    }

    // ==================== 版本列表 ====================

    private void refreshVersionList() {
        statusLabel.setText("正在获取版本列表...");

        new Thread(() -> {
            List<String> merged = new ArrayList<>();

            addLocalVersions(merged, activeGameDir);
            addLocalVersions(merged, Path.of(System.getProperty("user.home"), ".minecraft"));

            try {
                List<String> remote = new Downloader(activeGameDir).fetchAllVersions(showSnapshots);
                for (String v : remote) {
                    if (!merged.contains(v)) merged.add(v);
                }
            } catch (Exception ignored) {
            }

            for (String fallback : List.of("1.21.4", "1.20.1")) {
                if (!merged.contains(fallback)) merged.add(fallback);
            }

            Platform.runLater(() -> {
                String prev1 = versionBox.getValue();
                String prev2 = downloadVersionBox != null ? downloadVersionBox.getValue() : null;

                versionBox.getItems().setAll(merged);
                if (prev1 != null && merged.contains(prev1)) {
                    versionBox.getSelectionModel().select(prev1);
                } else if (!merged.isEmpty()) {
                    versionBox.getSelectionModel().selectFirst();
                }

                if (downloadVersionBox != null) {
                    downloadVersionBox.getItems().setAll(merged);
                    if (prev2 != null && merged.contains(prev2)) {
                        downloadVersionBox.getSelectionModel().select(prev2);
                    } else if (!merged.isEmpty()) {
                        downloadVersionBox.getSelectionModel().selectFirst();
                    }
                }

                String current = versionBox.getValue();
                if (current != null && heroVersionLabel != null) {
                    heroVersionLabel.setText(current);
                }
                statusLabel.setText("版本列表已更新（" + merged.size() + " 个）");
            });
        }).start();
    }

    private void addLocalVersions(List<String> out, Path dir) {
        Path versions = dir.resolve("versions");
        if (!Files.isDirectory(versions)) return;
        try (var s = Files.list(versions)) {
            s.filter(Files::isDirectory)
                    .map(p -> p.getFileName().toString())
                    .sorted(Comparator.reverseOrder())
                    .forEach(name -> {
                        if (!out.contains(name)) out.add(name);
                    });
        } catch (Exception ignored) {
        }
    }

    // ==================== 下载 / Fabric ====================

    private void downloadGame(String version) {
        statusLabel.setText("准备下载 " + version + "...");
        if (downloadProgress != null) {
            downloadProgress.setVisible(true);
            downloadProgress.setProgress(ProgressBar.INDETERMINATE_PROGRESS);
        }

        new Thread(() -> {
            try {
                Downloader downloader = new Downloader(activeGameDir);
                downloader.downloadVersion(version, progressText -> {
                    Platform.runLater(() -> {
                        statusLabel.setText(progressText);
                        updateProgressFromText(progressText);
                    });
                });
                Platform.runLater(() -> {
                    statusLabel.setText("下载完成！");
                    if (downloadProgress != null) {
                        downloadProgress.setProgress(1);
                        downloadProgress.setVisible(false);
                    }
                    refreshVersionList();
                });
            } catch (Exception ex) {
                Platform.runLater(() -> {
                    statusLabel.setText("下载失败: " + ex.getMessage());
                    if (downloadProgress != null) downloadProgress.setVisible(false);
                });
                ex.printStackTrace();
            }
        }).start();
    }

    private void updateProgressFromText(String text) {
        if (downloadProgress == null || text == null) return;
        Matcher m = Pattern.compile("(\\d+)/(\\d+)").matcher(text);
        if (m.find()) {
            long done = Long.parseLong(m.group(1));
            long total = Long.parseLong(m.group(2));
            if (total > 0) {
                downloadProgress.setProgress((double) done / total);
                return;
            }
        }
        downloadProgress.setProgress(ProgressBar.INDETERMINATE_PROGRESS);
    }

    private void downloadFabric(String mcVersion) {
        statusLabel.setText("准备下载 Fabric...");
        new Thread(() -> {
            try {
                Downloader downloader = new Downloader(activeGameDir);
                String fabricId = downloader.installFabric(mcVersion, progressText ->
                        Platform.runLater(() -> statusLabel.setText(progressText)));

                Platform.runLater(() -> {
                    statusLabel.setText("Fabric 安装完成：" + fabricId);
                    refreshVersionList();
                    if (!versionBox.getItems().contains(fabricId)) {
                        versionBox.getItems().add(0, fabricId);
                    }
                    versionBox.getSelectionModel().select(fabricId);
                    if (downloadVersionBox != null) {
                        if (!downloadVersionBox.getItems().contains(fabricId)) {
                            downloadVersionBox.getItems().add(0, fabricId);
                        }
                        downloadVersionBox.getSelectionModel().select(fabricId);
                    }
                });
            } catch (Exception ex) {
                Platform.runLater(() -> statusLabel.setText("Fabric 安装失败: " + ex.getMessage()));
                ex.printStackTrace();
            }
        }).start();
    }

    // ==================== 启动 ====================

    private void launchGame(Button btn, String version) {
        btn.setDisable(true);
        btn.setText("正在启动…");

        new Thread(() -> {
            try {
                if (uuid.isEmpty()) {
                    uuid = UUID.nameUUIDFromBytes(("OfflinePlayer:" + username).getBytes())
                            .toString().replace("-", "");
                }

                LaunchService service = new LaunchService(activeGameDir);
                service.setMaxMemory(maxMem);
                service.setCustomJavaPath(customJavaPath);

                List<String> cmd = service.buildLaunchCommand(version, username, uuid, accessToken);

                String javaExe = cmd.get(0);
                List<String> args = cmd.subList(1, cmd.size());

                Path logDir = activeGameDir.resolve("logs");
                Files.createDirectories(logDir);

                Path argsFile = logDir.resolve("launch-args-" + version + ".txt");
                StringBuilder sb = new StringBuilder();
                for (String a : args) {
                    sb.append(escapeArg(a)).append(System.lineSeparator());
                }
                Files.writeString(argsFile, sb.toString());

                Path gameLog = logDir.resolve("custom-launcher-" + version + ".log");
                ProcessBuilder pb = new ProcessBuilder(javaExe, "@" + argsFile.toAbsolutePath());
                pb.directory(activeGameDir.toFile());
                pb.redirectErrorStream(true);
                pb.redirectOutput(ProcessBuilder.Redirect.to(gameLog.toFile()));

                Process process = pb.start();

                Platform.runLater(() -> {
                    btn.setText("游戏运行中…");
                    statusLabel.setText("游戏已拉起，日志：" + gameLog.getFileName());
                });

                int exitCode = process.waitFor();

                Platform.runLater(() -> {
                    btn.setDisable(false);
                    btn.setText("启动游戏");
                    if (exitCode == 0) {
                        statusLabel.setText("游戏已正常退出");
                    } else {
                        statusLabel.setText("游戏异常退出 (code " + exitCode + ")，查看 logs/custom-launcher-" + version + ".log");
                    }
                });

            } catch (IllegalStateException ex) {
                Platform.runLater(() -> {
                    btn.setDisable(false);
                    btn.setText("启动游戏");
                    statusLabel.setText("Java 环境缺失");
                    new Alert(Alert.AlertType.ERROR, ex.getMessage(), ButtonType.OK).show();
                });
            } catch (Exception ex) {
                Platform.runLater(() -> {
                    btn.setDisable(false);
                    btn.setText("启动游戏");
                    statusLabel.setText("启动出错: " + ex.getMessage());
                });
                ex.printStackTrace();
            }
        }).start();
    }

    private static String escapeArg(String arg) {
        if (arg == null || arg.isEmpty()) return "\"\"";
        boolean needQuote = arg.contains(" ")
                || arg.contains("\t")
                || arg.contains("\"")
                || arg.startsWith("#");
        if (!needQuote) return arg;
        String escaped = arg.replace("\\", "\\\\").replace("\"", "\\\"");
        return "\"" + escaped + "\"";
    }

    // ==================== 通用 UI 工具 ====================

    private void applyAuroraWin11Theme() {
        try {
            Class<?> cls = Class.forName("io.github.lxwise.aurora.themes.Win11Light");
            Object theme = cls.getDeclaredConstructor().newInstance();
            String css = (String) cls.getMethod("getUserAgentStylesheet").invoke(theme);
            if (css != null) Application.setUserAgentStylesheet(css);
        } catch (Throwable ignored) {
        }
    }

    private Button windowButton(String text, boolean isClose) {
        Button btn = new Button(text);
        btn.getStyleClass().add(isClose ? "win11-close-btn" : "win11-window-btn");
        btn.setPrefSize(46, 38);
        btn.setFocusTraversable(false);
        return btn;
    }

    private VBox card() {
        VBox box = new VBox(8);
        box.getStyleClass().add("win11-card");
        box.setPadding(new Insets(14, 16, 14, 16));
        return box;
    }

    private StackPane icon(String svgPath, double size, String fill) {
        SVGPath svg = new SVGPath();
        svg.setContent(svgPath);
        svg.setFill(Color.web(fill));
        double scale = size / 24.0;
        svg.setScaleX(scale);
        svg.setScaleY(scale);
        StackPane box = new StackPane(svg);
        box.setMinSize(size, size);
        box.setPrefSize(size, size);
        box.setMaxSize(size, size);
        return box;
    }

    // ==================== CSS（Base64 方式，避免 % 报错） ====================

    private String getWin11Css() {
        String css = """
            .win11-root {
                -fx-background-color: #F3F5F8;
                -fx-background-radius: 14;
                -fx-border-color: rgba(0,0,0,0.10);
                -fx-border-radius: 14;
                -fx-effect: dropshadow(gaussian, rgba(0,0,0,0.20), 28, 0, 0, 10);
                -fx-font-family: "Microsoft YaHei UI", "Segoe UI", sans-serif;
            }
            .win11-root-max {
                -fx-background-radius: 0;
                -fx-border-radius: 0;
                -fx-effect: null;
            }
            .logo-badge {
                -fx-background-color: linear-gradient(to bottom right, #0B5CAB, #3B9EFF);
                -fx-background-radius: 8;
                -fx-min-width: 26; -fx-min-height: 26;
                -fx-max-width: 26; -fx-max-height: 26;
            }
            .logo-text {
                -fx-text-fill: white; -fx-font-size: 11px; -fx-font-weight: 800;
            }
            .win11-title { -fx-font-size: 13px; -fx-font-weight: 600; -fx-text-fill: #1A1A1A; }
            .win11-window-btn {
                -fx-background-color: transparent; -fx-background-radius: 0;
                -fx-text-fill: #1A1A1A; -fx-font-size: 14px; -fx-cursor: hand;
            }
            .win11-window-btn:hover { -fx-background-color: rgba(0,0,0,0.06); }
            .win11-close-btn {
                -fx-background-color: transparent; -fx-background-radius: 0;
                -fx-text-fill: #1A1A1A; -fx-font-size: 14px; -fx-cursor: hand;
            }
            .win11-close-btn:hover { -fx-background-color: #C42B1C; -fx-text-fill: white; }
            .nav-bar {
                -fx-background-color: #FFFFFF;
                -fx-border-color: transparent transparent #E6E8EB transparent;
                -fx-border-width: 0 0 1 0;
            }
            .nav-btn {
                -fx-background-color: transparent; -fx-background-radius: 8;
                -fx-text-fill: #444444; -fx-font-size: 13px;
                -fx-padding: 8 18; -fx-cursor: hand;
            }
            .nav-btn:hover { -fx-background-color: rgba(0,0,0,0.05); }
            .nav-btn-active {
                -fx-background-color: #E8F1FB;
                -fx-text-fill: #0067C0;
                -fx-font-weight: 600;
            }
            .win11-card {
                -fx-background-color: #FFFFFF;
                -fx-background-radius: 12;
                -fx-border-color: #E6E8EB;
                -fx-border-radius: 12;
                -fx-effect: dropshadow(gaussian, rgba(0,0,0,0.06), 14, 0, 0, 4);
            }
            .card-label { -fx-font-size: 12px; -fx-text-fill: #707070; }
            .account-name { -fx-font-size: 15px; -fx-font-weight: 700; -fx-text-fill: #1A1A1A; }
            .info-value { -fx-font-size: 12px; -fx-text-fill: #333333; }
            .avatar {
                -fx-background-color: linear-gradient(to bottom right, #0B5CAB, #3B9EFF);
                -fx-background-radius: 999;
                -fx-min-width: 46; -fx-min-height: 46;
                -fx-max-width: 46; -fx-max-height: 46;
            }
            .avatar-letter {
                -fx-text-fill: white; -fx-font-size: 19px; -fx-font-weight: 800;
            }
            .badge {
                -fx-background-color: #E8F1FB;
                -fx-text-fill: #0067C0;
                -fx-background-radius: 999;
                -fx-padding: 3 10;
                -fx-font-size: 11px;
                -fx-font-weight: 600;
            }
            .badge-green {
                -fx-background-color: #E6F4EA;
                -fx-text-fill: #137333;
                -fx-background-radius: 999;
                -fx-padding: 3 10;
                -fx-font-size: 11px;
                -fx-font-weight: 600;
            }
            .badge-orange {
                -fx-background-color: #FEF7E0;
                -fx-text-fill: #B06000;
                -fx-background-radius: 999;
                -fx-padding: 3 10;
                -fx-font-size: 11px;
                -fx-font-weight: 600;
            }
            .hero-banner {
                -fx-background-color: linear-gradient(to bottom right, #0B4F9C, #1975C5 55%, #4DA3FF);
                -fx-background-radius: 14;
                -fx-effect: dropshadow(gaussian, rgba(11,79,156,0.28), 18, 0, 0, 6);
            }
            .hero-sub {
                -fx-text-fill: rgba(255,255,255,0.78);
                -fx-font-size: 11px; -fx-font-weight: 700;
            }
            .hero-title {
                -fx-text-fill: white;
                -fx-font-size: 30px; -fx-font-weight: 800;
            }
            .hero-badge {
                -fx-background-color: rgba(255,255,255,0.95);
                -fx-text-fill: #0067C0;
                -fx-background-radius: 999;
                -fx-padding: 4 10;
                -fx-font-size: 11px; -fx-font-weight: 700;
            }
            .hero-badge-soft {
                -fx-background-color: rgba(255,255,255,0.22);
                -fx-text-fill: white;
                -fx-background-radius: 999;
                -fx-padding: 4 10;
                -fx-font-size: 11px; -fx-font-weight: 600;
            }
            .win11-combo {
                -fx-background-color: #FFFFFF; -fx-background-radius: 8;
                -fx-border-color: #D6D9DE; -fx-border-radius: 8;
                -fx-padding: 7 12; -fx-font-size: 13px; -fx-text-fill: #1A1A1A;
            }
            .win11-combo .list-cell {
                -fx-background-color: transparent;
                -fx-text-fill: #1A1A1A;
                -fx-padding: 6 10;
            }
            .win11-combo .list-cell:hover { -fx-background-color: #E8F1FB; }
            .win11-primary {
                -fx-background-color: #0067C0; -fx-background-radius: 9;
                -fx-text-fill: white; -fx-font-size: 14px; -fx-font-weight: 600;
                -fx-padding: 10 0; -fx-cursor: hand;
            }
            .win11-primary:hover { -fx-background-color: #1975C5; }
            .win11-primary:pressed { -fx-background-color: #005A9E; }
            .win11-primary-large {
                -fx-background-color: linear-gradient(to right, #0067C0, #2B88D8);
                -fx-background-radius: 12;
                -fx-text-fill: white; -fx-font-size: 17px; -fx-font-weight: 700;
                -fx-cursor: hand;
                -fx-effect: dropshadow(gaussian, rgba(0,103,192,0.32), 16, 0, 0, 5);
            }
            .win11-primary-large:hover {
                -fx-background-color: linear-gradient(to right, #1975C5, #3B9EFF);
            }
            .win11-primary-large:pressed {
                -fx-background-color: linear-gradient(to right, #005A9E, #1975C5);
            }
            .win11-secondary {
                -fx-background-color: #FFFFFF; -fx-background-radius: 9;
                -fx-border-color: #D6D9DE; -fx-border-radius: 9;
                -fx-text-fill: #1A1A1A; -fx-font-size: 13px;
                -fx-padding: 9 0; -fx-cursor: hand;
            }
            .win11-secondary:hover { -fx-background-color: #F7F9FC; }
            .icon-button {
                -fx-background-color: #FFFFFF; -fx-background-radius: 8;
                -fx-border-color: #D6D9DE; -fx-border-radius: 8;
                -fx-padding: 8; -fx-cursor: hand;
            }
            .icon-button:hover { -fx-background-color: #F7F9FC; }
            .win11-status { -fx-font-size: 11px; -fx-text-fill: #777777; }
            .mod-title { -fx-font-size: 15px; -fx-font-weight: 700; -fx-text-fill: #1A1A1A; }
            .mod-author { -fx-font-size: 12px; -fx-text-fill: #0067C0; }
            .mod-desc { -fx-font-size: 12px; -fx-text-fill: #555555; -fx-line-spacing: 3; }
            .form-label { -fx-font-size: 12px; -fx-text-fill: #555555; }
            .text-field-win11 {
                -fx-background-color: #FFFFFF; -fx-background-radius: 8;
                -fx-border-color: #D6D9DE; -fx-border-radius: 8;
                -fx-padding: 8 12; -fx-font-size: 13px;
            }
            .check-box-win11 { -fx-font-size: 13px; -fx-text-fill: #1A1A1A; }
            .progress-bar-win11 .track {
                -fx-background-color: #E6E8EB;
                -fx-background-radius: 4;
            }
            .progress-bar-win11 .bar {
                -fx-background-color: linear-gradient(to right, #0067C0, #3B9EFF);
                -fx-background-radius: 4;
                -fx-background-insets: 0;
            }
            """;

        return "data:text/css;base64," +
                Base64.getEncoder().encodeToString(css.getBytes(StandardCharsets.UTF_8));
    }
}