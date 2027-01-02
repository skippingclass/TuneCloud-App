'use strict';

const {
  app,
  BrowserWindow,
  Menu,
  Tray,
  ipcMain,
  shell,
  globalShortcut,
  nativeImage,
  dialog,
  session,
} = require('electron');
const path = require('node:path');
const { ConfigStore, normalizeServerUrl } = require('./config');
const { MpvEngine } = require('./mpv-engine');
const { MprisService } = require('./mpris');

// Identify TuneCloud cleanly to PipeWire / PulseAudio so Linux desktops give it its own
// unmuted stream profile & icon instead of colliding with generic "Chromium" stream rules.
if (process.platform === 'linux') {
  process.env['PULSE_PROP_application.id'] = 'tunecloud-desktop';
  process.env['PULSE_PROP_application.name'] = 'TuneCloud';
  process.env['PULSE_PROP_application.icon_name'] = 'tunecloud-desktop';
  process.env['PULSE_PROP_media.role'] = 'music';
}

// Linux Wayland + PipeWire flags.
// Disable Chromium's hardcoded `org.mpris.MediaPlayer2.chromium.instance*` service on Linux
// because we expose our own native `org.mpris.MediaPlayer2.tunecloud` via MprisService.
app.setName('TuneCloud');
if (process.platform === 'linux') {
  app.commandLine.appendSwitch('disable-features', 'HardwareMediaKeyHandling,MediaSessionService');
  app.commandLine.appendSwitch('enable-features', 'WaylandWindowDecorations,OverlayScrollbars');
  app.commandLine.appendSwitch('ozone-platform-hint', 'auto');
} else {
  app.commandLine.appendSwitch('enable-features', 'HardwareMediaKeyHandling,MediaSessionService,OverlayScrollbars');
}
app.commandLine.appendSwitch('autoplay-policy', 'no-user-gesture-required');

const gotLock = app.requestSingleInstanceLock();
if (!gotLock) {
  app.quit();
  process.exit(0);
}

let configStore = null;
let mpvEngine = null;
let mprisService = null;
let mainWindow = null;
let connectWindow = null;
let tray = null;
let isQuitting = false;
let lastConnectError = '';
let currentAuthToken = '';
let mpvLiveState = {
  positionSec: 0,
  durationSec: 0,
  playing: false,
};
let nowPlayingState = {
  title: '',
  artist: '',
  album: '',
  artUrl: '',
  playing: false,
  hasTrack: false,
  positionSec: 0,
  durationSec: 0,
  volume: 1,
  documentTitle: 'TuneCloud',
};

const ASSETS_DIR = path.join(__dirname, '..', 'assets');
const APP_ICON_PATH = path.join(ASSETS_DIR, 'icon.png');
const TRAY_ICON_PATH = path.join(ASSETS_DIR, 'icon-tray.png');

function sendMediaCommand(cmd, arg) {
  if (mainWindow && !mainWindow.isDestroyed()) {
    mainWindow.webContents.send('desktop:media-command', cmd, arg);
  }
}

function showMainOrConnect() {
  const target = mainWindow && !mainWindow.isDestroyed() ? mainWindow : connectWindow;
  if (!target || target.isDestroyed()) {
    openAppEntry();
    return;
  }
  if (target.isMinimized()) target.restore();
  target.show();
  target.focus();
}

function rebuildTrayMenu() {
  if (!tray) return;
  const cfg = configStore.getAll();
  const trackLabel = nowPlayingState.title
    ? `${nowPlayingState.title}${nowPlayingState.artist ? ` — ${nowPlayingState.artist}` : ''}`
    : 'TuneCloud';

  tray.setToolTip(trackLabel);

  const template = [
    { label: trackLabel, enabled: false },
    { type: 'separator' },
    {
      label: mainWindow?.isVisible() ? 'Hide TuneCloud' : 'Show TuneCloud',
      click: () => {
        if (mainWindow && !mainWindow.isDestroyed() && mainWindow.isVisible()) {
          mainWindow.hide();
        } else {
          showMainOrConnect();
        }
        rebuildTrayMenu();
      },
    },
    { type: 'separator' },
    {
      label: nowPlayingState.playing ? 'Pause' : 'Play',
      click: () => sendMediaCommand('playPause'),
    },
    {
      label: 'Next Track',
      click: () => sendMediaCommand('next'),
    },
    {
      label: 'Previous Track',
      click: () => sendMediaCommand('previous'),
    },
    { type: 'separator' },
    {
      label: 'Audio Engine',
      submenu: [
        {
          label: 'Web Audio (0ms Dual-Deck)',
          type: 'radio',
          checked: cfg.audioEngine !== 'mpv',
          click: () => switchAudioEngine('web'),
        },
        {
          label: `mpv JSON IPC (${mpvEngine.isAvailable() ? 'Bit-perfect' : 'mpv not found'})`,
          type: 'radio',
          checked: cfg.audioEngine === 'mpv',
          click: () => switchAudioEngine('mpv'),
        },
      ],
    },
    {
      label: 'Minimize to Tray on Close',
      type: 'checkbox',
      checked: Boolean(cfg.minimizeToTray),
      click: (item) => {
        configStore.update({ minimizeToTray: item.checked });
      },
    },
    {
      label: 'Switch Server / Settings…',
      click: () => openConnectWindow(''),
    },
    { type: 'separator' },
    {
      label: 'Quit TuneCloud',
      click: () => {
        isQuitting = true;
        app.quit();
      },
    },
  ];

  tray.setContextMenu(Menu.buildFromTemplate(template));
}

function createTray() {
  if (tray) return;
  try {
    const iconImg = nativeImage.createFromPath(TRAY_ICON_PATH);
    tray = new Tray(iconImg.isEmpty() ? nativeImage.createFromPath(APP_ICON_PATH) : iconImg);
    tray.on('click', () => {
      if (mainWindow && !mainWindow.isDestroyed() && mainWindow.isVisible()) {
        mainWindow.hide();
      } else {
        showMainOrConnect();
      }
      rebuildTrayMenu();
    });
    rebuildTrayMenu();
  } catch (err) {
    console.warn('[TuneCloud Tray] Tray unavailable:', err.message);
  }
}

function buildAppMenu() {
  const cfg = configStore.getAll();
  const template = [
    {
      label: 'TuneCloud',
      submenu: [
        {
          label: 'Switch Server / Audio Engine…',
          accelerator: 'CmdOrCtrl+Shift+S',
          click: () => openConnectWindow(''),
        },
        {
          label: 'Reload',
          accelerator: 'CmdOrCtrl+R',
          click: () => mainWindow?.webContents.reload(),
        },
        {
          label: 'Force Reload (Clear Cache)',
          accelerator: 'CmdOrCtrl+Shift+R',
          click: () => mainWindow?.webContents.reloadIgnoringCache(),
        },
        { type: 'separator' },
        {
          label: 'Minimize to Tray on Close',
          type: 'checkbox',
          checked: Boolean(cfg.minimizeToTray),
          click: (item) => {
            configStore.update({ minimizeToTray: item.checked });
            rebuildTrayMenu();
          },
        },
        { type: 'separator' },
        {
          label: 'Quit TuneCloud',
          accelerator: 'CmdOrCtrl+Q',
          click: () => {
            isQuitting = true;
            app.quit();
          },
        },
      ],
    },
    {
      label: 'View',
      submenu: [
        { role: 'zoomIn' },
        { role: 'zoomOut' },
        { role: 'resetZoom' },
        { type: 'separator' },
        { role: 'togglefullscreen' },
        { role: 'toggleDevTools' },
      ],
    },
    {
      label: 'Playback',
      submenu: [
        { label: 'Play / Pause', click: () => sendMediaCommand('playPause') },
        { label: 'Next Track', click: () => sendMediaCommand('next') },
        { label: 'Previous Track', click: () => sendMediaCommand('previous') },
      ],
    },
  ];
  Menu.setApplicationMenu(Menu.buildFromTemplate(template));
}

function switchAudioEngine(engine) {
  const next = engine === 'mpv' ? 'mpv' : 'web';
  if (next === 'mpv' && !mpvEngine.isAvailable()) {
    dialog.showMessageBox({
      type: 'warning',
      title: 'mpv not found',
      message: 'Could not find mpv on this system.',
      detail: 'Install mpv (e.g. pacman -S mpv / apt install mpv) or set a custom mpv path in Switch Server / Settings.',
    });
    rebuildTrayMenu();
    return;
  }
  configStore.update({ audioEngine: next });
  if (next !== 'mpv') {
    mpvEngine.stopProcess();
  }
  rebuildTrayMenu();
  // Recreate BrowserWindow so preload boots cleanly with the chosen audio engine
  if (mainWindow && !mainWindow.isDestroyed()) {
    const url = configStore.getAll().serverUrl;
    const oldWin = mainWindow;
    mainWindow = null;
    oldWin.destroy();
    if (url) createMainWindow(url);
  }
}

async function probeTuneCloudServer(rawUrl) {
  const normalized = normalizeServerUrl(rawUrl);
  if (!normalized) {
    return { ok: false, error: 'Enter a valid http:// or https:// server URL' };
  }
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), 8000);
  try {
    // Check either TuneCloud web root or OpenSubsonic ping
    const res = await fetch(`${normalized}/api/health`, {
      method: 'GET',
      signal: controller.signal,
    }).catch(() => null);
    if (res && (res.ok || res.status === 401 || res.status === 404)) {
      // Fallback verify HTML/root responds
      const rootRes = await fetch(normalized, { method: 'GET', signal: controller.signal });
      if (rootRes.ok || rootRes.status === 401) {
        return { ok: true, serverUrl: normalized };
      }
    }
    const direct = await fetch(normalized, { method: 'GET', signal: controller.signal });
    if (direct.ok || direct.status === 401 || direct.status === 302) {
      return { ok: true, serverUrl: normalized };
    }
    return { ok: false, error: `Server responded with HTTP ${direct.status}` };
  } catch (err) {
    return {
      ok: false,
      error: err.name === 'AbortError'
        ? 'Connection timed out (8s). Check URL, Wi-Fi, or Tailscale.'
        : (err.message || 'Could not connect to server'),
    };
  } finally {
    clearTimeout(timer);
  }
}

function openConnectWindow(errorMessage = '') {
  lastConnectError = errorMessage || '';
  if (connectWindow && !connectWindow.isDestroyed()) {
    connectWindow.focus();
    connectWindow.reload();
    return;
  }

  connectWindow = new BrowserWindow({
    width: 420,
    height: 520,
    resizable: false,
    backgroundColor: '#000000',
    icon: APP_ICON_PATH,
    autoHideMenuBar: true,
    title: 'TuneCloud',
    webPreferences: {
      preload: path.join(__dirname, 'connect-preload.js'),
      contextIsolation: true,
      nodeIntegration: false,
      sandbox: true,
    },
  });

  connectWindow.setMenuBarVisibility(false);
  connectWindow.loadFile(path.join(__dirname, 'connect.html'));
  connectWindow.on('closed', () => {
    connectWindow = null;
    if (!mainWindow || mainWindow.isDestroyed()) {
      isQuitting = true;
      app.quit();
    }
  });
}

function createMainWindow(serverUrl) {
  const cfg = configStore.getAll();
  const bounds = cfg.windowBounds || {};

  const win = new BrowserWindow({
    width: bounds.width || 1380,
    height: bounds.height || 880,
    x: Number.isFinite(bounds.x) ? bounds.x : undefined,
    y: Number.isFinite(bounds.y) ? bounds.y : undefined,
    minWidth: 820,
    minHeight: 580,
    show: false,
    backgroundColor: '#000000',
    icon: APP_ICON_PATH,
    autoHideMenuBar: true,
    title: 'TuneCloud',
    webPreferences: {
      preload: path.join(__dirname, 'preload.js'),
      contextIsolation: true,
      nodeIntegration: false,
      sandbox: false,
      backgroundThrottling: false,
    },
  });

  win.setMenuBarVisibility(false);
  mainWindow = win;

  if (bounds.maximized) {
    win.maximize();
  }

  win.once('ready-to-show', () => {
    if (!cfg.startMinimized) {
      win.show();
    }
  });

  // Save window bounds cleanly (debounced)
  let boundsTimer = null;
  const persistBounds = () => {
    if (!win || win.isDestroyed()) return;
    if (boundsTimer) clearTimeout(boundsTimer);
    boundsTimer = setTimeout(() => {
      if (!win || win.isDestroyed()) return;
      const maximized = win.isMaximized();
      const b = maximized ? win.getNormalBounds() : win.getBounds();
      configStore.update({
        windowBounds: {
          width: b.width,
          height: b.height,
          x: b.x,
          y: b.y,
          maximized,
        },
      });
    }, 450);
  };
  win.on('resize', persistBounds);
  win.on('move', persistBounds);
  win.on('maximize', persistBounds);
  win.on('unmaximize', persistBounds);

  // Minimize to tray instead of quitting when enabled; otherwise quit cleanly on close
  win.on('close', (e) => {
    if (!isQuitting && configStore.getAll().minimizeToTray && tray) {
      e.preventDefault();
      win.hide();
      rebuildTrayMenu();
    } else if (!isQuitting) {
      isQuitting = true;
    }
  });

  win.on('closed', () => {
    if (mainWindow === win) mainWindow = null;
  });

  // External links open in system browser
  win.webContents.setWindowOpenHandler(({ url }) => {
    if (/^https?:\/\//i.test(url)) {
      shell.openExternal(url);
    }
    return { action: 'deny' };
  });

  // Offline / unreachable server -> show friendly TuneCloud switcher instead of raw Chromium error
  win.webContents.on('did-fail-load', (_event, errorCode, errorDescription, validatedURL, isMainFrame) => {
    if (!isMainFrame || errorCode === -3) return; // Ignore subframes & aborted navigations
    const msg = `Cannot reach ${validatedURL || serverUrl}: ${errorDescription} (${errorCode})`;
    openConnectWindow(msg);
  });

  // Keyboard shortcuts directly inside window
  win.webContents.on('before-input-event', (event, input) => {
    if (input.type !== 'keyDown') return;
    if ((input.control || input.meta) && input.shift && input.key.toLowerCase() === 's') {
      event.preventDefault();
      openConnectWindow('');
    }
  });

  win.loadURL(serverUrl);
}

function registerIpc() {
  ipcMain.handle('connect:get-state', () => ({
    config: configStore.getAll(),
    mpvAvailable: mpvEngine.isAvailable(),
    lastError: lastConnectError,
  }));

  ipcMain.handle('connect:submit', async (_event, payload) => {
    const rawUrl = payload?.serverUrl || '';
    const engine = payload?.audioEngine === 'mpv' ? 'mpv' : 'web';
    const customMpvPath = String(payload?.customMpvPath || '').trim();

    mpvEngine.setCustomPath(customMpvPath);
    if (engine === 'mpv' && !mpvEngine.isAvailable()) {
      return {
        ok: false,
        error: 'mpv binary not found. Install mpv (e.g. pacman -S mpv) or pick Web Audio.',
      };
    }

    const probe = await probeTuneCloudServer(rawUrl);
    if (!probe.ok) return probe;

    configStore.update({
      serverUrl: probe.serverUrl,
      audioEngine: engine,
      customMpvPath,
    });
    lastConnectError = '';
    rebuildTrayMenu();

    if (mainWindow && !mainWindow.isDestroyed()) {
      const oldWin = mainWindow;
      mainWindow = null;
      oldWin.destroy();
    }
    createMainWindow(probe.serverUrl);

    if (connectWindow && !connectWindow.isDestroyed()) {
      connectWindow.close();
    }
    return { ok: true };
  });

  ipcMain.on('desktop:get-engine', (event) => {
    event.returnValue = configStore.getAll().audioEngine === 'mpv' ? 'mpv' : 'web';
  });

  ipcMain.on('desktop:auth-token', (_event, token) => {
    currentAuthToken = typeof token === 'string' ? token.trim() : '';
  });

  ipcMain.handle('desktop:get-config', () => configStore.getAll());
  ipcMain.handle('desktop:update-config', (_event, patch) => {
    const updated = configStore.update(patch || {});
    if (typeof patch?.customMpvPath === 'string') {
      mpvEngine.setCustomPath(patch.customMpvPath);
    }
    rebuildTrayMenu();
    return updated;
  });
  ipcMain.handle('desktop:open-switcher', () => {
    openConnectWindow('');
  });
  ipcMain.handle('desktop:open-external', (_event, url) => {
    if (typeof url === 'string' && /^https?:\/\//i.test(url)) {
      shell.openExternal(url);
    }
  });

  ipcMain.on('desktop:now-playing', (_event, payload) => {
    if (!payload || typeof payload !== 'object') return;
    const isMpv = configStore?.getAll().audioEngine === 'mpv';
    const prevTraySig = `${nowPlayingState.title}|${nowPlayingState.artist}|${nowPlayingState.playing}`;
    nowPlayingState = {
      title: String(payload.title || ''),
      artist: String(payload.artist || ''),
      album: String(payload.album || ''),
      artUrl: String(payload.artUrl || ''),
      playing: isMpv ? mpvLiveState.playing : Boolean(payload.playing),
      hasTrack: Boolean(payload.hasTrack || payload.title),
      positionSec: isMpv ? mpvLiveState.positionSec : (Number(payload.positionSec) || 0),
      durationSec: isMpv ? mpvLiveState.durationSec : (Number(payload.durationSec) || 0),
      volume: isMpv ? mpvEngine.volume : (Number.isFinite(Number(payload.volume)) ? Number(payload.volume) : nowPlayingState.volume),
      documentTitle: String(payload.documentTitle || 'TuneCloud'),
    };
    const nextTraySig = `${nowPlayingState.title}|${nowPlayingState.artist}|${nowPlayingState.playing}`;
    if (nextTraySig !== prevTraySig) {
      rebuildTrayMenu();
    }
    if (mprisService) {
      mprisService.update(nowPlayingState);
    }
  });

  // mpv IPC endpoints (used when audioEngine === 'mpv')
  ipcMain.handle('mpv:load', (_e, opts) => mpvEngine.load(opts.url, opts));
  ipcMain.handle('mpv:play', () => mpvEngine.play());
  ipcMain.handle('mpv:pause', () => mpvEngine.pause());
  ipcMain.handle('mpv:seek', (_e, sec) => mpvEngine.seek(sec));
  ipcMain.handle('mpv:volume', (_e, vol) => mpvEngine.setVolume(vol));
  ipcMain.handle('mpv:mute', (_e, muted) => mpvEngine.setMuted(muted));
  ipcMain.handle('mpv:stop', () => mpvEngine.stop());
}

function wireMpvEvents() {
  const forward = (type, value) => {
    if (mainWindow && !mainWindow.isDestroyed()) {
      mainWindow.webContents.send('mpv:event', { type, value });
    }
  };
  let lastMprisPosPush = 0;
  mpvEngine.on('time-pos', (v) => {
    mpvLiveState.positionSec = v;
    forward('time-pos', v);
    const now = Date.now();
    if (mprisService && now - lastMprisPosPush > 900) {
      lastMprisPosPush = now;
      nowPlayingState.positionSec = v;
      mprisService.update(nowPlayingState);
    }
  });
  mpvEngine.on('duration', (v) => {
    mpvLiveState.durationSec = v;
    nowPlayingState.durationSec = v;
    forward('duration', v);
    if (mprisService) mprisService.update(nowPlayingState);
  });
  mpvEngine.on('pause', (v) => {
    mpvLiveState.playing = !v;
    nowPlayingState.playing = !v;
    forward('pause', v);
    rebuildTrayMenu();
    if (mprisService) mprisService.update(nowPlayingState);
  });
  mpvEngine.on('buffering', (v) => forward('buffering', v));
  mpvEngine.on('loaded', () => {
    mpvLiveState.playing = true;
    nowPlayingState.playing = true;
    forward('loaded');
    if (mprisService) mprisService.update(nowPlayingState);
  });
  mpvEngine.on('ended', () => {
    mpvLiveState.playing = false;
    nowPlayingState.playing = false;
    forward('ended');
    if (mprisService) mprisService.update(nowPlayingState);
  });
  mpvEngine.on('error', (msg) => {
    console.error('[TuneCloud mpv]', msg);
    forward('error', msg);
  });
}

function registerGlobalMediaKeys() {
  // Best-effort global media keys (Linux DEs handle MPRIS2 natively; this adds extra Windows/X11 coverage)
  const bindings = [
    ['MediaPlayPause', 'playPause'],
    ['MediaNextTrack', 'next'],
    ['MediaPreviousTrack', 'previous'],
  ];
  for (const [accel, cmd] of bindings) {
    try {
      globalShortcut.register(accel, () => sendMediaCommand(cmd));
    } catch {}
  }
}

function openAppEntry() {
  const cfg = configStore.getAll();
  if (cfg.serverUrl) {
    createMainWindow(cfg.serverUrl);
  } else {
    openConnectWindow('');
  }
}

app.on('second-instance', () => {
  showMainOrConnect();
});

function wireStreamAuthHeader() {
  // Attach synced Bearer token to /api/stream/* requests when not already present,
  // ensuring Web Audio playback works even over plain HTTP LAN/Tailscale URLs where
  // Chromium drops Secure session cookies.
  session.defaultSession.webRequest.onBeforeSendHeaders(
    { urls: ['*://*/api/stream/*'] },
    (details, callback) => {
      const headers = { ...details.requestHeaders };
      const hasAuth = Object.keys(headers).some((k) => k.toLowerCase() === 'authorization');
      if (!hasAuth && currentAuthToken) {
        headers.Authorization = `Bearer ${currentAuthToken}`;
      }
      callback({ requestHeaders: headers });
    },
  );
}

app.whenReady().then(() => {
  configStore = new ConfigStore(path.join(app.getPath('userData'), 'tunecloud-desktop.json'));
  mpvEngine = new MpvEngine({
    customPath: configStore.getAll().customMpvPath,
    resourcesPath: process.resourcesPath || '',
  });

  mprisService = new MprisService({
    onCommand: (cmd, arg) => sendMediaCommand(cmd, arg),
    onRaise: () => showMainOrConnect(),
    onQuit: () => {
      isQuitting = true;
      app.quit();
    },
  });
  mprisService.start().catch(() => {});

  wireStreamAuthHeader();
  wireMpvEvents();
  registerIpc();
  buildAppMenu();
  createTray();
  registerGlobalMediaKeys();
  openAppEntry();
});

app.on('before-quit', () => {
  isQuitting = true;
  globalShortcut.unregisterAll();
  if (mprisService) mprisService.dispose();
  if (mpvEngine) mpvEngine.dispose();
});

app.on('window-all-closed', () => {
  if (process.platform !== 'darwin' && isQuitting) {
    app.quit();
  }
});

for (const sig of ['SIGINT', 'SIGTERM']) {
  process.on(sig, () => {
    isQuitting = true;
    if (mprisService) mprisService.dispose();
    if (mpvEngine) mpvEngine.dispose();
    app.quit();
  });
}
