package com.group_finity.mascot;

import com.group_finity.mascot.assistant.AssistantBubble;
import java.awt.Desktop;
import java.awt.Rectangle;
import java.lang.ref.WeakReference;
import java.net.URI;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.ArrayBlockingQueue;
import javax.swing.*;

/** Per-mascot presentation over application-wide sign-ins and chat rooms. */
final class LiveChat {
    private static final int MAX_PENDING = 80;
    private static final String SHARED_ROOM_SETTING = "LiveChatSharedRoom";
    private static final java.util.logging.Logger LOG = java.util.logging.Logger.getLogger(LiveChat.class.getName());
    private static final LiveChatVoices VOICES = new LiveChatVoices(System::nanoTime);
    // Menus and ownership changes run on the EDT. Room callbacks run on provider workers.
    private static final EnumMap<Service, Account> ACCOUNTS = new EnumMap<>(Service.class);
    private static final ArrayList<RoomSession> ROOMS = new ArrayList<>();
    private static volatile RoomSession sharedRoom;
    private static int trackingViews;
    private static boolean allowAutomaticSharedRoom = true;

    private final Mascot mascot;
    private final ArrayBlockingQueue<RoomLine> pending = new ArrayBlockingQueue<>(MAX_PENDING);
    private volatile RoomSession privateRoom;
    private volatile boolean tracksChatter;
    private volatile Boolean trackingOverride;
    private volatile LiveChatVoices.Room savedPrivateRoom;
    private volatile LiveChatVoices.Voice voice;
    private AssistantBubble bubble;
    private LiveChatVoices.Room bubbleRoom;
    private boolean showedChatterLabel;
    private Timer presenter;

    private record RoomLine(LiveChatVoices.Room room, LiveChatClient.ChatMessage message) {}

    LiveChat(Mascot mascot) { this.mascot = mascot; }

    static void restoreSignIns() {
        runOnEdt(() -> {
            for (Service platform : Service.values()) {
                if (ACCOUNTS.containsKey(platform)) continue;
                String clientId = clientId(platform);
                if (!registered(platform, clientId)) continue;
                var credentials = new LiveChatCredentials(credentialKey(platform, clientId));
                if (!credentials.exists()) continue;
                var account = new Account(platform, clientId, credentials, null, true);
                ACCOUNTS.put(platform, account);
                account.client.start(true);
            }
        });
    }

    void restoreSettings(com.group_finity.mascot.config.SavedMascotData.Entry saved) {
        if (saved != null) {
            savedPrivateRoom = parseRoom(saved.get("chatRoom"));
            String mode = saved.get("chatTracking");
            if ("true".equals(mode) || "false".equals(mode)) trackingOverride = Boolean.valueOf(mode);
        }
        refreshVoiceMode();
        if (savedPrivateRoom != null) runOnEdt(() -> {
            var account = ACCOUNTS.get(savedPrivateRoom.service());
            if (account != null && account.signedIn) restorePrivateRoom(account);
        });
    }

    void saveSettings(java.util.Map<String, String> settings) {
        var room = savedPrivateRoom;
        if (room != null) settings.put("chatRoom", roomSetting(room));
        var mode = trackingOverride;
        if (mode != null) settings.put("chatTracking", mode.toString());
    }

    private static String roomSetting(LiveChatVoices.Room room) {
        return room.service().name() + ":" + room.channel();
    }

    static LiveChatVoices.Room parseRoom(String setting) {
        if (setting == null) return null;
        int colon = setting.indexOf(':');
        if (colon < 0) return null;
        Service service = switch (setting.substring(0, colon)) {
            case "TWITCH" -> Service.TWITCH;
            case "YOUTUBE" -> Service.YOUTUBE;
            default -> null;
        };
        if (service == null) return null;
        String channel = setting.substring(colon + 1);
        String validated = service == Service.TWITCH ? channelLogin(channel) : youtubeVideo(channel);
        return !channel.isEmpty() && channel.equals(validated) ? new LiveChatVoices.Room(service, channel) : null;
    }

    private static LiveChatVoices.Room savedSharedRoom() {
        return parseRoom(Main.getInstance().getProperties().getProperty(SHARED_ROOM_SETTING));
    }

    boolean canCompose() {
        var room = viewRoom();
        return tracksChatter ? VOICES.writer(room) != null : writer(room) != null;
    }

    JMenu voiceMenu() {
        JMenu menu = new JMenu("Chat Voice");
        var group = new ButtonGroup();
        addVoiceOption(menu, group, "Use mascot type setting", null);
        addVoiceOption(menu, group, "Mirror a room for this mascot", false);
        addVoiceOption(menu, group, "Track a chatter in the shared room", true);
        menu.addSeparator();
        var props = Main.getInstance().getProperties();
        String imageSet = mascot.getImageSet();
        String key = voiceSetting(imageSet);
        var defaultForType = new JCheckBoxMenuItem("Use the shared room by default for " + imageSet,
            Boolean.parseBoolean(props.getProperty(key)));
        defaultForType.addActionListener(event -> {
            if (defaultForType.isSelected()) props.setProperty(key, "true");
            else props.remove(key);
            Main.getInstance().updateConfigFile();
            if (mascot.getManager() != null) {
                for (Mascot other : mascot.getManager().mascotsSnapshot()) {
                    if (imageSet.equals(other.getImageSet())) other.liveChat.refreshVoiceMode();
                }
            }
            refreshVoiceMode();
        });
        menu.add(defaultForType);
        if (tracksChatter) {
            String name = voice == null ? null : VOICES.name(voice);
            var room = trackingRoom();
            if (room != null) {
                boolean connected = VOICES.writer(room) != null;
                menu.add(menuStatus((connected ? "Listening to " : "Disconnected from ") + roomLabel(room)));
            }
            menu.add(menuStatus(name != null ? "Voice: " + name
                : room == null ? "Waiting for a chat room to connect" : "Waiting for an available chatter"));
        }
        return menu;
    }

    private void addVoiceOption(JMenu menu, ButtonGroup group, String label, Boolean mode) {
        var item = new JRadioButtonMenuItem(label, java.util.Objects.equals(trackingOverride, mode));
        item.addActionListener(event -> {
            trackingOverride = mode;
            refreshVoiceMode();
            var room = savedPrivateRoom;
            if (!tracksChatter && room != null) {
                var account = ACCOUNTS.get(room.service());
                if (account != null && account.signedIn) restorePrivateRoom(account);
            }
            Main.getInstance().updateConfigFile();
        });
        group.add(item);
        menu.add(item);
    }

    private static String voiceSetting(String imageSet) { return "LiveChatTrackChatter." + imageSet; }

    void refreshVoiceMode() {
        boolean typeDefault = Boolean.parseBoolean(Main.getInstance().getProperties().getProperty(voiceSetting(mascot.getImageSet())));
        if (!typeDefault && !tracksChatter && trackingOverride == null && !SwingUtilities.isEventDispatchThread()) return;
        runOnEdt(() -> {
            if (mascot.isDisposed()) return;
            boolean enabled = trackingOverride != null ? trackingOverride : Boolean.parseBoolean(
                Main.getInstance().getProperties().getProperty(voiceSetting(mascot.getImageSet())));
            if (enabled == tracksChatter) return;
            tracksChatter = enabled;
            pending.clear();
            removeBubble();
            if (enabled) {
                trackingViews++;
                if (voice == null) voice = new LiveChatVoices.Voice();
                if (sharedRoom == null && savedSharedRoom() == null && allowAutomaticSharedRoom) {
                    for (int index = ROOMS.size() - 1; index >= 0; index--) {
                        RoomSession candidate = ROOMS.get(index);
                        if (!candidate.joining && candidate.client.isConnected()) {
                            setSharedRoom(candidate);
                            break;
                        }
                    }
                }
                if (!mascot.isFainted()) VOICES.listen(voice, null);
            } else {
                VOICES.pause(voice);
                stopTracking();
                var room = savedPrivateRoom;
                if (room != null) {
                    var account = ACCOUNTS.get(room.service());
                    if (account != null && account.signedIn) restorePrivateRoom(account);
                }
            }
            updatePresenter();
        });
    }

    void knockedOut() {
        if (voice == null) return;
        runOnEdt(() -> {
            if (voice != null) VOICES.release(voice);
            if (tracksChatter) removeBubble();
        });
    }

    enum Service {
        TWITCH("Twitch", "channel", "Enter a Twitch channel name or paste its link.", 500),
        YOUTUBE("YouTube", "live stream", "Paste a YouTube live video link.", 200);

        final String label;
        final String target;
        final String prompt;
        final int maxMessage;
        Service(String label, String target, String prompt, int maxMessage) {
            this.label = label;
            this.target = target;
            this.prompt = prompt;
            this.maxMessage = maxMessage;
        }
    }

    JMenu menu(Service platform) {
        JMenu menu = new JMenu(platform.label + " Chat");
        Account account = ACCOUNTS.get(platform);
        if (account == null) {
            var signIn = new JMenuItem("Sign in…");
            signIn.addActionListener(event -> signIn(platform));
            menu.add(signIn);
            return menu;
        }
        menu.add(menuStatus(account.signedIn ? "Signed in to " + platform.label : "Signing in to " + platform.label + "…"));
        if (account.signedIn) {
            RoomSession local = privateRoom;
            RoomSession shared = sharedRoom;
            addRoomMenu(menu, account, local, false);
            addRoomMenu(menu, account, shared, true);
        }
        menu.addSeparator();
        var signOut = new JMenuItem(account.signedIn ? "Sign out of " + platform.label : "Cancel sign-in");
        signOut.addActionListener(event -> account.signOut());
        menu.add(signOut);
        return menu;
    }

    private void addRoomMenu(JMenu menu, Account account, RoomSession session, boolean shared) {
        var room = session == null || session.account != account ? null : session.room;
        if (room != null) {
            boolean connected = session.client.isConnected();
            String title = shared ? "Shared room " : "This mascot's room ";
            menu.add(menuStatus(title + roomLabel(room) + (connected ? "" : " (disconnected)")));
            if (connected) {
                var compose = new JMenuItem("Write to " + roomLabel(room) + "…");
                compose.addActionListener(event -> compose(room));
                menu.add(compose);
            }
            var leave = new JMenuItem(shared ? "Leave the shared room" : "Leave this mascot's room");
            leave.addActionListener(event -> {
                if (shared && sharedRoom == session) {
                    allowAutomaticSharedRoom = false;
                    setSharedRoom(null);
                    Main.getInstance().getProperties().remove(SHARED_ROOM_SETTING);
                    Main.getInstance().updateConfigFile();
                }
                if (!shared && privateRoom == session) {
                    savedPrivateRoom = null;
                    detachPrivateRoom();
                    Main.getInstance().updateConfigFile();
                }
            });
            menu.add(leave);
        }
        if (!shared && tracksChatter) return;
        var select = new JMenuItem(shared ? "Choose the shared room…" : "Choose a room for this mascot…");
        select.addActionListener(event -> chooseRoom(account, shared));
        menu.add(select);
    }

    private static JMenuItem menuStatus(String label) {
        var item = new JMenuItem(label);
        item.setEnabled(false);
        return item;
    }

    private LiveChatVoices.Room trackingRoom() {
        return voice == null ? null : VOICES.trackingRoom(voice, null);
    }

    private LiveChatVoices.Room viewRoom() {
        RoomSession session = privateRoom;
        return tracksChatter ? trackingRoom() : session == null ? null : session.room;
    }

    private static String roomLabel(LiveChatVoices.Room room) {
        return room.service() == Service.TWITCH ? "#" + room.channel() : "YouTube live chat (" + room.channel() + ")";
    }

    private static String clientId(Service platform) {
        var props = Main.getInstance().getProperties();
        String bundledId = platform == Service.TWITCH ? TwitchChatClient.PUBLIC_CLIENT_ID : YouTubeChatClient.PUBLIC_CLIENT_ID;
        String key = platform == Service.TWITCH ? "TwitchClientId" : "YouTubeClientId";
        String clientId = props.getProperty(key, bundledId).strip();
        return clientId.isEmpty() ? bundledId : clientId;
    }

    private static boolean registered(Service platform, String clientId) {
        return platform == Service.TWITCH ? clientId.matches("[A-Za-z0-9]{10,80}")
            : clientId.matches("[A-Za-z0-9-]+[.]apps[.]googleusercontent[.]com");
    }

    private static String credentialKey(Service platform, String clientId) {
        return platform.name() + "-" + clientId;
    }

    private void signIn(Service platform) {
        if (mascot.isDisposed() || ACCOUNTS.containsKey(platform)) return;
        String clientId = clientId(platform);
        if (!registered(platform, clientId)) {
            JOptionPane.showMessageDialog(null, "This build needs Koaibo's " + platform.label
                + " app registration before it can open sign-in in your browser.",
                platform.label + " setup required", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        var credentials = new LiveChatCredentials(credentialKey(platform, clientId));
        var account = new Account(platform, clientId, credentials, this, false);
        ACCOUNTS.put(platform, account);
        account.client.start(false);
    }

    private void chooseRoom(Account account, boolean shared) {
        if (!account.signedIn || ACCOUNTS.get(account.platform) != account || mascot.isDisposed()) return;
        RoomSession previous = shared ? sharedRoom : privateRoom;
        if (previous != null && previous.joining) return;
        String value = previous != null && previous.account == account && previous.room != null ? previous.room.channel() : "";
        Service platform = account.platform;
        while (true) {
            Object input = JOptionPane.showInputDialog(null, platform.prompt,
                shared ? "Choose the shared " + platform.label + " room" : "Choose this mascot's " + platform.label + " room",
                JOptionPane.PLAIN_MESSAGE, null, null, value);
            if (input == null || ACCOUNTS.get(platform) != account || mascot.isDisposed()) return;
            value = input.toString();
            String chosen = platform == Service.TWITCH ? channelLogin(value) : youtubeVideo(value);
            if (chosen.isEmpty()) {
                JOptionPane.showMessageDialog(null, platform.prompt);
                continue;
            }
            if (previous != (shared ? sharedRoom : privateRoom) || previous != null && previous.joining) return;
            var target = new LiveChatVoices.Room(platform, chosen);
            if (previous != null && target.equals(previous.room) && previous.client.isConnected()) return;
            if (shared) {
                for (RoomSession existing : ROOMS) {
                    if (target.equals(existing.room) && existing.client.isConnected()) {
                        setSharedRoom(existing);
                        rememberSharedRoom(target);
                        return;
                    }
                }
            }
            joinRoom(account, this, shared, target, previous, false);
            return;
        }
    }

    private static void joinRoom(Account account, LiveChat viewer, boolean shared, LiveChatVoices.Room room,
                                 RoomSession previous, boolean restoring) {
        for (RoomSession session : ROOMS) {
            if (session.joining && session.sharedSelection == shared && (shared || session.viewer.get() == viewer)) return;
        }
        var candidate = new RoomSession(account, viewer, shared, room, restoring);
        ROOMS.add(candidate);
        candidate.join(previous);
    }

    private void restorePrivateRoom(Account account) {
        var room = savedPrivateRoom;
        if (room == null || room.service() != account.platform || privateRoom != null
            || tracksChatter || mascot.isDisposed()) return;
        joinRoom(account, this, false, room, null, true);
    }

    private static void restoreRooms(Account account) {
        var shared = savedSharedRoom();
        boolean restoreShared = shared != null && shared.service() == account.platform && sharedRoom == null;
        boolean fromPrivate = false;
        for (Mascot mascot : Main.getInstance().getManager().mascotsSnapshot()) {
            LiveChat chat = mascot.liveChat;
            if (restoreShared && !chat.tracksChatter && !mascot.isDisposed()
                && shared.equals(chat.savedPrivateRoom)) fromPrivate = true;
            chat.restorePrivateRoom(account);
        }
        if (restoreShared && !fromPrivate) joinRoom(account, null, true, shared, null, true);
    }

    private static void rememberSharedRoom(LiveChatVoices.Room room) {
        var props = Main.getInstance().getProperties();
        String setting = roomSetting(room);
        if (!setting.equals(props.setProperty(SHARED_ROOM_SETTING, setting))) Main.getInstance().updateConfigFile();
    }

    static String channelLogin(String value) {
        String name = value.strip().toLowerCase(Locale.ROOT);
        if (name.startsWith("#")) name = name.substring(1);
        if (name.matches("[a-z0-9_]{1,25}")) return name;
        try {
            if (!name.contains("://")) name = "https://" + name;
            URI uri = URI.create(name);
            String host = uri.getHost();
            if (!"https".equals(uri.getScheme()) || uri.getUserInfo() != null || uri.getPort() != -1
                    || !("twitch.tv".equals(host) || "www.twitch.tv".equals(host) || "m.twitch.tv".equals(host))) return "";
            String path = uri.getPath();
            if (path.matches("/[a-z0-9_]{1,25}/?")) return path.replace("/", "");
        } catch (IllegalArgumentException ignored) {
            // Ignore malformed links and keep the channel chooser open.
        }
        return "";
    }

    static String youtubeVideo(String value) {
        String input = value.strip();
        if (input.matches("[A-Za-z0-9_-]{11}")) return input;
        try {
            if (!input.contains("://")) input = "https://" + input;
            URI uri = URI.create(input);
            String host = uri.getHost();
            if (!"https".equals(uri.getScheme()) || uri.getUserInfo() != null || uri.getPort() != -1 || host == null)
                return "";
            String path = uri.getPath();
            String video = "";
            if ("youtu.be".equalsIgnoreCase(host) && path.matches("/[A-Za-z0-9_-]{11}/?")) {
                video = path.replace("/", "");
            } else if (java.util.Set.of("youtube.com", "www.youtube.com", "m.youtube.com").contains(host.toLowerCase(Locale.ROOT))) {
                if ("/watch".equals(path)) video = LiveChatSignIn.callbackParameters(uri.getRawQuery()).getOrDefault("v", "");
                else if (path.matches("/live/[A-Za-z0-9_-]{11}/?")) video = path.substring(6).replace("/", "");
            }
            return video.matches("[A-Za-z0-9_-]{11}") ? video : "";
        } catch (IllegalArgumentException ignored) {
            return "";
        }
    }

    private void updatePresenter() {
        if (tracksChatter || privateRoom != null) {
            if (presenter == null) {
                presenter = new Timer(160, event -> present());
                presenter.start();
            }
        } else if (presenter != null) {
            presenter.stop();
            presenter = null;
        }
    }

    private void present() {
        if (mascot.isDisposed()) return;
        if (tracksChatter) {
            if (mascot.isFainted()) {
                VOICES.release(voice);
                return;
            }
            VOICES.listen(voice, null);
            String name = VOICES.name(voice);
            Rectangle bounds = mascot.getBounds();
            if (bounds == null || name == null) return;
            var next = VOICES.poll(voice);
            if (next != null) {
                chatBubble(trackingRoom()).showChatterResponse(name, next.text(), next.mentionName(), bounds);
                showedChatterLabel = true;
            } else if (!showedChatterLabel) {
                chatBubble(trackingRoom()).showChatterLabel(name, bounds);
                showedChatterLabel = true;
            }
        } else {
            var next = pending.poll();
            var room = privateRoom;
            if (next != null && room != null && next.room().equals(room.room)) {
                var message = next.message();
                Rectangle bounds = mascot.getBounds();
                if (bounds != null) {
                    chatBubble(next.room()).showChatResponse(message.author() + ": " + message.text(),
                        message.mentionName(), bounds);
                }
            }
        }
    }

    private void showMessage(String text, LiveChatVoices.Room room) {
        Rectangle bounds = mascot.getBounds();
        if (bounds != null) chatBubble(room).showResponse(text, bounds);
    }

    private AssistantBubble chatBubble(LiveChatVoices.Room room) {
        if (bubble != null && !Objects.equals(room, bubbleRoom)) removeBubble();
        if (bubble == null || bubble.isFullyDespawned()) {
            bubbleRoom = room;
            bubble = AssistantBubble.forPublicChat((reply, message) -> send(room, reply), mascot.getImageSet());
            var anchor = mascot.getAnchor();
            bubble.setMascotRef(anchor.x, anchor.y, mascot.isLookRight());
            mascot.activeBubbles.add(bubble);
        }
        return bubble;
    }

    void compose() { compose(viewRoom()); }

    private void compose(LiveChatVoices.Room room) {
        if (mascot.isDisposed() || room == null || writer(room) == null) return;
        var input = new JTextField(40);
        int choice = JOptionPane.showOptionDialog(null, input, "Write to " + roomLabel(room),
            JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null, new Object[]{"Send", "Cancel"}, "Send");
        if (choice == 0 && !mascot.isDisposed()) send(room, input.getText());
    }

    private static LiveChatClient writer(LiveChatVoices.Room room) {
        if (room == null) return null;
        RoomSession shared = sharedRoom;
        if (shared != null && room.equals(shared.room) && shared.client.isConnected() && !shared.joining)
            return shared.client;
        for (RoomSession session : ROOMS)
            if (room.equals(session.room) && session.client.isConnected() && !session.joining) return session.client;
        return null;
    }

    private void send(LiveChatVoices.Room room, String text) {
        var client = writer(room);
        String message = text.strip();
        if (client == null || message.isEmpty()) return;
        Service platform = room.service();
        if (message.codePointCount(0, message.length()) > platform.maxMessage) {
            JOptionPane.showMessageDialog(null, platform.label + " messages can contain at most " + platform.maxMessage + " characters.");
            return;
        }
        client.send(room.channel(), message, error -> {
            if (error != null) runOnEdt(() -> {
                if (!mascot.isDisposed()) JOptionPane.showMessageDialog(null, error);
            });
        });
    }

    void close() {
        pending.clear();
        runOnEdt(() -> {
            if (voice != null) VOICES.release(voice);
            if (tracksChatter) {
                tracksChatter = false;
                stopTracking();
            }
            detachPrivateRoom();
        });
    }

    private void detachPrivateRoom() {
        RoomSession session = privateRoom;
        privateRoom = null;
        pending.clear();
        if (session != null && session != sharedRoom) session.close();
        removeBubble();
        updatePresenter();
    }

    private static void stopTracking() {
        trackingViews--;
        RoomSession session = sharedRoom;
        if (trackingViews == 0 && session != null && !session.sharedSelection && !session.hasPrivateView()) {
            setSharedRoom(null);
        }
    }

    private static void setSharedRoom(RoomSession next) {
        RoomSession previous = sharedRoom;
        if (previous == next) return;
        if (previous != null) VOICES.leave(previous.client);
        if (next != null) {
            VOICES.join(next.client, next.room);
            VOICES.followRoom(next.room);
        }
        sharedRoom = next;
        if (previous != null && !previous.hasPrivateView()) previous.close();
    }

    private void enqueue(RoomLine line) {
        if (!pending.offer(line)) {
            pending.poll();
            pending.offer(line);
        }
    }

    private void removeBubble() {
        showedChatterLabel = false;
        if (bubble == null) return;
        mascot.activeBubbles.remove(bubble);
        bubble.dispose();
        bubble = null;
        bubbleRoom = null;
    }

    private static void runOnEdt(Runnable task) {
        if (SwingUtilities.isEventDispatchThread()) task.run();
        else SwingUtilities.invokeLater(task);
    }

    private static final class Account {
        final Service platform;
        final LiveChatClient client;
        final LiveChatCredentials credentials;
        boolean signedIn;

        Account(Service platform, String clientId, LiveChatCredentials credentials, LiveChat requester, boolean restoring) {
            this.platform = platform;
            this.credentials = credentials;
            var view = new WeakReference<>(requester);
            var browser = (java.util.function.Consumer<URI>) uri -> runOnEdt(() -> {
                if (ACCOUNTS.get(platform) != this) return;
                try { Desktop.getDesktop().browse(uri); }
                catch (Exception e) {
                    close();
                    JOptionPane.showMessageDialog(null, "Koaibo could not open the browser for " + platform.label + " sign-in.");
                }
            });
            Runnable grant = () -> runOnEdt(() -> {
                if (ACCOUNTS.get(platform) != this || isClosed()) return;
                signedIn = true;
                restoreRooms(this);
                var chat = view.get();
                if (chat != null && !chat.mascot.isDisposed()
                    && (chat.tracksChatter ? savedSharedRoom() == null : chat.savedPrivateRoom == null)) {
                    chat.chooseRoom(this, chat.tracksChatter);
                }
            });
            java.util.function.Consumer<String> report = message -> runOnEdt(() -> {
                if (ACCOUNTS.get(platform) != this) return;
                if (isClosed()) close();
                if (restoring && !signedIn) LOG.warning("Could not restore the " + platform.label + " sign-in.");
                else JOptionPane.showMessageDialog(null, message);
            });
            client = platform == Service.TWITCH
                ? new TwitchChatClient(clientId, credentials, browser, grant, report, ignored -> {})
                : new YouTubeChatClient(clientId, credentials, browser, grant, report, ignored -> {});
        }

        boolean isClosed() { return client.isClosed(); }

        void signOut() {
            if (ACCOUNTS.get(platform) != this) return;
            if (signedIn) {
                try { credentials.forget(); }
                catch (java.io.IOException e) {
                    JOptionPane.showMessageDialog(null, "Koaibo could not remove the saved " + platform.label + " sign-in.");
                }
            }
            close();
        }

        void close() {
            if (!ACCOUNTS.remove(platform, this)) return;
            for (RoomSession room : new ArrayList<>(ROOMS)) if (room.account == this) room.close();
            client.close();
        }
    }

    private static final class RoomSession {
        final Account account;
        final LiveChatClient client;
        final LiveChatVoices.Room room;
        final WeakReference<LiveChat> viewer;
        final boolean sharedSelection;
        final boolean restoring;
        volatile boolean joining = true;

        RoomSession(Account account, LiveChat viewer, boolean sharedSelection, LiveChatVoices.Room room, boolean restoring) {
            this.account = account;
            this.viewer = new WeakReference<>(viewer);
            this.sharedSelection = sharedSelection;
            this.restoring = restoring;
            this.room = room;
            this.client = account.client.forRoom(this::report, this::receive);
        }

        void join(RoomSession previous) {
            client.join(room.channel(), () -> runOnEdt(() -> {
                LiveChat chat = viewer.get();
                if (!ROOMS.contains(this) || account.client.isClosed()
                    || (!sharedSelection && (chat == null || chat.mascot.isDisposed()))) {
                    close();
                    return;
                }
                RoomSession current = sharedSelection ? sharedRoom : chat.privateRoom;
                if (current != null && current != previous) {
                    close();
                    return;
                }
                joining = false;
                var savedShared = savedSharedRoom();
                if (sharedSelection || sharedRoom == null && (room.equals(savedShared)
                    || savedShared == null && allowAutomaticSharedRoom && trackingViews > 0)) {
                    setSharedRoom(this);
                    rememberSharedRoom(room);
                }
                if (!sharedSelection) {
                    chat.privateRoom = this;
                    boolean changed = !room.equals(chat.savedPrivateRoom);
                    chat.savedPrivateRoom = room;
                    chat.pending.clear();
                    chat.removeBubble();
                    chat.updatePresenter();
                    if (previous != null && previous != sharedRoom) previous.close();
                    if (changed) Main.getInstance().updateConfigFile();
                }
            }), error -> runOnEdt(() -> {
                if (!ROOMS.contains(this)) return;
                close();
                if (restoring) {
                    LOG.warning("Could not restore a " + account.platform.label + " chat room.");
                    return;
                }
                JOptionPane.showMessageDialog(null, error);
                LiveChat chat = viewer.get();
                if (chat != null && !chat.mascot.isDisposed()) chat.chooseRoom(account, sharedSelection);
            }));
        }

        private boolean hasPrivateView() {
            LiveChat chat = viewer.get();
            return chat != null && chat.privateRoom == this;
        }

        void receive(LiveChatClient.ChatMessage message) {
            if (joining || client.isClosed()) return;
            if (sharedRoom == this) VOICES.receive(client, message);
            LiveChat chat = viewer.get();
            if (chat != null && chat.privateRoom == this && !chat.tracksChatter && !chat.mascot.isDisposed()) {
                chat.enqueue(new RoomLine(room, message));
            }
        }

        void report(String status) {
            runOnEdt(() -> {
                if (!ROOMS.contains(this)) return;
                LiveChat chat = viewer.get();
                if (client.isClosed()) {
                    close();
                    if (restoring) LOG.warning("Could not restore a " + account.platform.label + " chat room.");
                }
                if (!restoring && chat != null && !chat.mascot.isDisposed()) chat.showMessage(status, room);
            });
        }

        void close() {
            if (!ROOMS.remove(this)) return;
            if (sharedRoom == this) setSharedRoom(null);
            LiveChat chat = viewer.get();
            if (chat != null && chat.privateRoom == this) {
                chat.privateRoom = null;
                chat.pending.clear();
                chat.removeBubble();
                chat.updatePresenter();
            }
            client.close();
        }
    }
}
