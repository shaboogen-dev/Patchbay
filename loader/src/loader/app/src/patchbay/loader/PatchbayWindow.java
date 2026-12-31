package patchbay.loader;

import javax.swing.*;
import javax.swing.border.*;
import javax.swing.event.*;
import javax.swing.table.*;
import java.awt.*;
import java.awt.event.*;
import java.io.IOException;
import java.net.URI;
import java.nio.file.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.function.Consumer;

import static patchbay.loader.PatchbayStyle.*;

/**
 * Patchbay, the control window: Mods, Devices, Maps, Errors, Sessions and Settings in the sidebar, each with
 * a count; Mods and Devices each have an Installed and an Available tab. The footer has Load, Stop / Quit and
 * the status line. Selecting a row (click or Enter)
 * shows a selection bar with that item's options above the error strip; Esc clears it. A mod's
 * right-click menu has its own actions, Disable Mod among them: a disabled mod is set aside (not
 * listed unless Show is Disabled, never loaded, its errors hidden) until Enable Mod. Only tick
 * boxes tick. Long text (a README, a session's log) opens in the full-window reader. While an error
 * blocks Load, Load is greyed and a red strip says why. No motion, no tooltips.
 */
final class PatchbayWindow {
    enum Page {
        MODS("Mods"),GET_MODS("Mods"),DEVICES("Devices"),GET_DEVICES("Devices"),THEMES("Themes"),GET_THEMES("Themes"),
        FONTS("Fonts"),GET_FONTS("Fonts"),ICONS("Icons"),GET_ICONS("Icons"),MAPS("Maps"),ERRORS("Errors"),SESSIONS("Sessions"),SETTINGS("Settings");
        final String title;
        Page(String title){this.title=title;}
        /** The sidebar entry this page is under: an Available tab is under its Installed tab's entry. */
        Page nav(){for(Section s:LIBRARY)if(s.available()==this)return s.installed();return this;}
    }
    /**
     * One entry of the sidebar's Library group: a kind of thing Patchbay installs. A kind with {@code available}
     * is one page with Installed and Available tabs (Mods, Devices); without, a page of its own (Maps). Another
     * kind (themes, plug-in panels, Grid recipes) is a row here, its two pages built with {@link #libraryPage}, and
     * its counts in {@link #counts}.
     */
    record Section(Page installed,Page available){}
    static final List<Section> LIBRARY=List.of(new Section(Page.MODS,Page.GET_MODS),new Section(Page.DEVICES,Page.GET_DEVICES),
        new Section(Page.THEMES,Page.GET_THEMES),new Section(Page.FONTS,Page.GET_FONTS),new Section(Page.ICONS,Page.GET_ICONS),new Section(Page.MAPS,null));
    private static Section section(Page p){for(Section s:LIBRARY)if(s.installed()==p.nav())return s;return null;}
    private static final DateTimeFormatter SESSION_DATE=DateTimeFormatter.ofPattern("d MMM uuuu, h:mm a").withZone(ZoneId.systemDefault());
    private static final String NO_SESSION_WINDOW="patchbay-window-";

    private final BmlService service;
    private final JFrame frame=new JFrame(AppText.NAME);
    private final CardLayout rootCards=new CardLayout();
    private final JPanel root=new JPanel(rootCards);
    private final CardLayout pageCards=new CardLayout();
    private final JPanel pages=new JPanel(pageCards);
    private final ReaderPanel reader=new ReaderPanel(this::closeReader);
    private Page page=Page.MODS;
    private final Map<Page,NavItem> nav=new EnumMap<>(Page.class);

    // ---- what was read ----
    /** The mods, ticks, issues and what blocks Load: shared with the command line ({@link ModsState}). */
    private final ModsState st;
    private boolean loaded;
    private long readGeneration;
    private volatile boolean busy;
    private boolean sessionRunning,launchCheckRunning,toolCheckRunning;
    private SessionInfo runningSession;

    // ---- Mods ----
    private final JTextField search=field("Search mods…");
    private final JComboBox<String> show=combo(new String[]{"All","Ticked","Unticked","Favourites","Disabled"});
    private final FlatButton refresh=new FlatButton("Refresh"),addMod=new FlatButton("Install from File…"),modLink=new FlatButton("Install from Link…");
    /** Update All on Installed: every mod with an update from its source. */
    private final FlatButton modsUpdateAll=new FlatButton("Update All",Kind.PRIMARY);
    private final JLabel modsMeta=new JLabel();
    private final ModsModel modsModel=new ModsModel();
    private final ListTable modsTable=new ListTable(modsModel);
    private String selectedMod;
    /** Mods starred as favourites, by ID: shown with a star and under Show Favourites; loading ignores them. */
    private final Set<String> favourites=new TreeSet<>();

    // ---- Get Mods ----
    private final Sources sources;
    private Sources.Catalog catalog=Sources.Catalog.EMPTY;
    /** Patchbay's own releases: the newest Patchbay and the maps release's packs (the cache until checked). */
    private final PatchbayReleases releases;
    private PatchbayReleases.Info releaseInfo=PatchbayReleases.Info.NONE;
    /** Patchbay's update in place: the download, the swap on Restart, the previous version. */
    private final PatchbayUpdate updater;
    private boolean updateBusy;
    private javax.swing.Timer updateWait;
    private boolean releasesChecking,mapDownloading;
    private final JLabel versionLabel=new JLabel(),updateLabel=new JLabel();
    private List<Sources.Row> getRows=List.of();
    private boolean sourcesRefreshing;
    private String selectedGet;
    private final JTextField getSearch=field("Search mods…");
    private final JComboBox<String> getShow=combo(new String[]{"All","Not installed","Installed","Updates"});
    /** Which source's mods Get Mods lists: "All sources", then each source that is on. */
    private static final String ALL_SOURCES="All sources";
    private final JComboBox<String> getSource=combo(new String[]{ALL_SOURCES});
    private boolean fillingSourceFilter;
    private final FlatButton checkAll=new FlatButton("Check All"),getSources=new FlatButton("Sources…");
    private final JLabel getMeta=new JLabel();
    private final SimpleModel<Sources.Row> getModel=new SimpleModel<>("Name","Author","Source","Version","Status");
    private final ListTable getTable=new ListTable(getModel);
    /** While sources are checked on GitHub: a centred message over an empty list, else a strip above the list. */
    private final CardLayout getCards=new CardLayout(),modsCards=new CardLayout();
    private final JPanel modsContent=new JPanel(modsCards);
    private final JPanel getContent=new JPanel(getCards),progressStrip=new JPanel(new BorderLayout(14,0));
    private final JLabel checkingTitle=label("Checking sources…",semibold(17),TEXT),checkingLine=label("",ui(13),MUTED),checkingDetail=label("",ui(13),MUTED);
    private final JLabel stripLine=label("",ui(13),TEXT),stripDetail=label("",ui(13),MUTED);
    private final PrepareBar checkingBar=new PrepareBar(),stripBar=new PrepareBar();
    private Sources.Progress progress;

    // ---- Devices ----
    private final Devices devices;
    private Devices.Catalog deviceCatalog=Devices.Catalog.EMPTY;
    /** Device Folders as read (Installed), and what the sources offer against it (Available). */
    private List<Devices.Found> found=List.of();
    private List<Devices.Row> deviceRows=List.of();
    private boolean devicesReading;

    // ---- Themes, Fonts, Icons (Framework: Themes) ----
    private final Themes themes;
    private Themes.Catalog themeCatalog=Themes.Catalog.EMPTY;
    private volatile Themes.Catalog nextThemes;
    /** The theme folders as read (Installed), and what the sources offer against them (Available). */
    private List<Themes.Found> themeFound=List.of();
    private List<Themes.Row> themeRows=List.of();
    /** Whether Framework: Themes is installed, and whether it reads the components folder (where Patchbay installs). */
    private boolean themesFramework=true,componentsListed=true;
    private final Map<Themes.Part,ThemePages> themePages=new EnumMap<>(Themes.Part.class);
    private final JTextField devicesSearch=field("Search devices…"),getDevicesSearch=field("Search devices…");
    private final JComboBox<String> devicesShow=combo(new String[]{"All","From sources","From links","Non-Patchbay Installs","Not used"});
    private final JComboBox<String> getDevicesSource=combo(new String[]{ALL_SOURCES});
    private final FlatButton deviceFoldersButton=new FlatButton("Device Folders…"),deviceLink=new FlatButton("Install from Link…"),deviceFile=new FlatButton("Install from File…"),
        devicesUpdateAll=new FlatButton("Update All",Kind.PRIMARY),devicesRefresh=new FlatButton("Refresh"),
        devicesCheckAll=new FlatButton("Check All"),devicesSources=new FlatButton("Sources…");
    private final JLabel devicesMeta=new JLabel(),getDevicesMeta=new JLabel();
    private final SimpleModel<Devices.Found> devicesModel=new SimpleModel<>("Name","Description","Version","Author","From","");
    private final ListTable devicesTable=new ListTable(devicesModel);
    private final SimpleModel<Devices.Row> getDevicesModel=new SimpleModel<>("Name","Author","Source","Version","Status");
    private final ListTable getDevicesTable=new ListTable(getDevicesModel);
    private final CardLayout devicesCards=new CardLayout(),getDevicesCards=new CardLayout();
    private final JPanel devicesContent=new JPanel(devicesCards),getDevicesContent=new JPanel(getDevicesCards);
    /** The tab strips: one on each of the four pages. */
    private final Map<Page,TabStrip> tabs=new EnumMap<>(Page.class);

    // ---- Maps ----
    private final JLabel mapsMeta=new JLabel();
    private final JPanel mapsStatus=new JPanel(new BorderLayout()),mapsOthers=new JPanel();
    private final CardLayout mapsCards=new CardLayout();
    private final JPanel mapsList=new JPanel(mapsCards);
    private final SimpleModel<MapPacks.Pack> mapsModel=new SimpleModel<>("Map","OS","Size","Status","Version");
    private final ListTable mapsTable=new ListTable(mapsModel);
    /** Outside Debug Mode the page is a status page, its buttons in the toolbar; Debug Mode shows the compact page. */
    private final StatusPage mapsPage=new StatusPage(PageIcons.MAPS,"","");
    private final JPanel mapsBar=new JPanel(new BorderLayout());
    private final CardLayout mapsBodyCards=new CardLayout();
    private final JPanel mapsBody=new JPanel(mapsBodyCards);
    private final FlatButton getMap=new FlatButton("Check Now"),importMap=new FlatButton("Import Map…"),openMaps=new FlatButton("Open Folder");

    // ---- Errors ----
    private final JLabel errorsMeta=new JLabel();
    private final SimpleModel<PackageInventory.Issue> errorsModel=new SimpleModel<>("Severity","Package","Problem","Fix");
    private final ListTable errorsTable=new ListTable(errorsModel);
    private final CardLayout errorsCards=new CardLayout();
    private final JPanel errorsContent=new JPanel(errorsCards);

    // ---- Sessions ----
    private final JLabel sessionsMeta=new JLabel();
    private final SimpleModel<SessionArchive> sessionsModel=new SimpleModel<>("","Started","Status","Mode","Mods");
    private final ListTable sessionsTable=new ListTable(sessionsModel);
    private final CardLayout sessionsCards=new CardLayout();
    private final JPanel sessionsContent=new JPanel(sessionsCards);
    private final JPanel cleanupNotice=new JPanel(new BorderLayout());
    private final FlatButton clearAll=new FlatButton("Clear All");
    private int exportCount;
    private boolean sessionsReading;
    private String selectedSession;
    private javax.swing.Timer sessionsPoll;

    // ---- Settings ----
    private final JPanel settingsContent=new JPanel();
    private final Switch showDebug=new Switch("Show Debug Mode beside Load",true);

    // ---- below the pages ----
    private final JPanel selectionBar=new JPanel(new BorderLayout());
    /** The pages, with the selection bar floating over their bottom edge on pages that want it (Get Mods). */
    private final JLayeredPane pageLayer=new JLayeredPane(){
        @Override public void doLayout(){
            pages.setBounds(0,0,getWidth(),getHeight());
            if(selectionBar.getParent()==this){
                selectionBar.setSize(getWidth(),selectionBar.getHeight());
                int h=Math.min(getHeight(),selectionBar.getPreferredSize().height);
                selectionBar.setBounds(0,getHeight()-h,getWidth(),h);
            }
            SwingUtilities.invokeLater(PatchbayWindow.this::fitListsToBar);
        }
        @Override public Dimension getPreferredSize(){return pages.getPreferredSize();}
        @Override public Dimension getMinimumSize(){return pages.getMinimumSize();}
    };
    private JPanel bottomStack;
    private final JPanel errorStrip=new JPanel(new BorderLayout());
    private final JLabel stripText=shrinkingLabel("",ui(13),TEXT),stripFix=shrinkingLabel("",ui(13),MUTED);
    private final FlatButton showInErrors=new FlatButton("Show in Errors");
    private final JLabel status=shrinkingLabel("Reading mods…",ui(13),MUTED);
    private final StatusDot statusDot=new StatusDot();
    private final PrepareBar prepareBar=new PrepareBar();
    private final Tick debugMode=new Tick("Debug Mode");
    private final FlatButton stop=new FlatButton("Stop / Quit");
    private final LoadButton load=new LoadButton();
    private javax.swing.Timer prepareProgressPoll,sessionIdentityPoll;
    private String watchedIdentity="";
    private long watchGeneration;
    private boolean sessionRefreshPending;

    PatchbayWindow(BmlService service){
        this.service=service;
        this.st=new ModsState(service);
        this.sources=new Sources(service.paths());
        sources.load();
        this.devices=new Devices(service.paths(),sources);
        devices.load();
        this.themes=new Themes(service.paths(),sources);
        themes.load();
        themePages.put(Themes.Part.THEME,new ThemePages(Themes.Part.THEME,Page.THEMES,Page.GET_THEMES,"theme","themes"));
        themePages.put(Themes.Part.FONTS,new ThemePages(Themes.Part.FONTS,Page.FONTS,Page.GET_FONTS,"font set","font sets"));
        themePages.put(Themes.Part.ICONS,new ThemePages(Themes.Part.ICONS,Page.ICONS,Page.GET_ICONS,"icon set","icon sets"));
        this.releases=new PatchbayReleases(service.paths());
        releaseInfo=releases.cached();
        updater=new PatchbayUpdate(service.paths().root);
        for(String broken:service.brokenSessionFolders()){
            int colon=broken.indexOf(':');
            String id=colon<0?broken:broken.substring(0,colon),why=colon<0?"":broken.substring(colon+1).strip();
            st.startupIssues.add(new PackageInventory.Issue("SESSION_FOLDER_UNREADABLE",PackageInventory.Severity.WARNING,
                service.paths().sessionsDir.resolve(id),"A session folder can't be read: "+id+(why.isEmpty()?"":" ("+why+")")+".",
                "Open its location and delete the folder if you don't need it; nothing else is affected."));
        }
        favourites.addAll(service.config().favouriteMods());
        lookNotes=Skins.read(service.paths(),service.config().lookInUse()).notes();
        lookIssues();
        build();
    }

    /** Held while the window is open, so the command line can tell ({@code status}: window.open). */
    private InstallLocks.Held windowLock;

    void show(){
        try{windowLock=InstallLocks.tryHold(service.paths().stateDir,InstallLocks.WINDOW);}catch(IOException ignored){}
        // The dark title bar is asked for before the window is first shown, by a title only it has.
        String unique=NO_SESSION_WINDOW+UUID.randomUUID();
        frame.setTitle(unique);
        frame.addNotify();
        darkTitleBar(frame,unique);
        frame.setTitle(AppText.NAME);
        frame.setVisible(true);
        modsTable.requestFocusInWindow();
        readEverything(true);
        refreshSessionState();
        readSessions();
    }

    // =====================================================================================
    // Building
    // =====================================================================================
    private void build(){
        frame.setDefaultCloseOperation(WindowConstants.EXIT_ON_CLOSE);
        // A downloaded update goes into place when the window closes (Patchbay isn't reopened).
        frame.addWindowListener(new WindowAdapter(){
            @Override public void windowClosing(WindowEvent e){installOnClose();}
        });
        frame.setMinimumSize(new Dimension(980,650));
        frame.setSize(1250,835);frame.setLocationByPlatform(true);
        frame.setIconImages(appIcons());
        frame.setBackground(FRAME);
        if(BmlPaths.MAC)try{
            if(Taskbar.isTaskbarSupported()&&Taskbar.getTaskbar().isSupported(Taskbar.Feature.ICON_IMAGE))
                Taskbar.getTaskbar().setIconImage(appIcons().get(4));
        }catch(RuntimeException unsupported){}

        JPanel main=new JPanel(new BorderLayout());main.setBackground(FRAME);
        main.add(buildSidebar(),BorderLayout.WEST);
        JPanel right=new JPanel(new BorderLayout());right.setBackground(WELL);
        pages.setBackground(WELL);
        pages.add(buildModsPage(),Page.MODS.name());
        pages.add(buildGetModsPage(),Page.GET_MODS.name());
        pages.add(buildDevicesPage(),Page.DEVICES.name());
        pages.add(buildGetDevicesPage(),Page.GET_DEVICES.name());
        for(ThemePages t:themePages.values()){pages.add(t.buildInstalled(),t.installed.name());pages.add(t.buildAvailable(),t.available.name());}
        pages.add(buildMapsPage(),Page.MAPS.name());
        pages.add(buildErrorsPage(),Page.ERRORS.name());
        pages.add(buildSessionsPage(),Page.SESSIONS.name());
        pages.add(buildSettingsPage(),Page.SETTINGS.name());
        pageLayer.add(pages,JLayeredPane.DEFAULT_LAYER);
        right.add(pageLayer,BorderLayout.CENTER);
        JPanel bottom=new JPanel();bottom.setLayout(new BoxLayout(bottom,BoxLayout.Y_AXIS));bottomStack=bottom;
        buildSelectionBar();buildErrorStrip();
        bottom.add(selectionBar);bottom.add(errorStrip);bottom.add(buildFooter());
        right.add(bottom,BorderLayout.SOUTH);
        main.add(right,BorderLayout.CENTER);
        root.add(main,"main");root.add(reader,"reader");
        // Escape anywhere in the window (not the reader, which closes on it, nor a dialog) clears the page's selection.
        main.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE,0),"unpick-page");
        main.getActionMap().put("unpick-page",new AbstractAction(){@Override public void actionPerformed(ActionEvent e){
            if(barExpanded){toggleBar(false);return;}
            JTable t=table(page);
            if(t!=null)t.clearSelection();
        }});
        frame.setContentPane(root);

        int menu=Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx();
        frame.getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(KeyEvent.VK_F,menu),"find");
        frame.getRootPane().getActionMap().put("find",new AbstractAction(){@Override public void actionPerformed(ActionEvent e){
            closeReader();activate(Page.MODS);search.requestFocusInWindow();search.selectAll();
        }});
        frame.getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(KeyEvent.VK_O,menu),"add-mod");
        frame.getRootPane().getActionMap().put("add-mod",new AbstractAction(){@Override public void actionPerformed(ActionEvent e){chooseMods();}});
        installModDrop();
        frame.addWindowFocusListener(new WindowAdapter(){
            // The command line may have changed the ticks, the settings or the session meanwhile.
            @Override public void windowGainedFocus(WindowEvent e){
                applyLook(false); // a skin file edited meanwhile shows at once
                if(loaded&&!busy){readEverything(false);sessionMaybeChanged();}
            }
        });
        activate(Page.MODS);
        updateControls();
    }

    private JComponent buildSidebar(){
        JPanel side=new JPanel(){
            @Override public Dimension getPreferredSize(){return new Dimension(208,super.getPreferredSize().height);}
        };
        side.setLayout(new BoxLayout(side,BoxLayout.Y_AXIS));
        side.setBackground(FRAME);side.setBorder(new MatteBorder(0,0,0,1,SHADOW));
        JLabel brand=label(AppText.NAME,semibold(24),TEXT);brand.setIcon(markIcon(24));brand.setIconTextGap(9);
        brand.setBorder(new EmptyBorder(18,18,0,18));
        side.add(left(brand));
        // The version under the name, and "Update available" under it only when a newer release exists (no version
        // number: it would be cut off at the sidebar's width; the tooltip and the dialog name it).
        versionLabel.setText("Version "+JavaPreparer.LOADER_VERSION);versionLabel.setFont(ui(12));versionLabel.setForeground(DIM);
        versionLabel.setBorder(new EmptyBorder(2,51,0,18));
        side.add(left(versionLabel));
        updateLabel.setFont(semibold(12));updateLabel.setForeground(ACCENT);updateLabel.setBorder(new EmptyBorder(2,51,0,18));
        updateLabel.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        updateLabel.addMouseListener(new MouseAdapter(){
            @Override public void mouseClicked(MouseEvent e){updateClicked();}
            @Override public void mouseEntered(MouseEvent e){updateLabel.setForeground(TEXT);}
            @Override public void mouseExited(MouseEvent e){updateLabel.setForeground(ACCENT);}
        });
        side.add(left(updateLabel));
        side.add(Box.createVerticalStrut(4));
        showUpdate();
        side.add(left(group("Library")));
        for(Section s:LIBRARY)side.add(left(navItem(s.installed())));
        JPanel rule=new JPanel(){{setOpaque(false);setBorder(new CompoundBorder(new EmptyBorder(10,18,0,18),new MatteBorder(1,0,0,0,LINE)));}
            @Override public Dimension getMaximumSize(){return new Dimension(Integer.MAX_VALUE,11);}};
        side.add(left(rule));
        side.add(left(group("System")));
        for(Page p:List.of(Page.ERRORS,Page.SESSIONS,Page.SETTINGS))side.add(left(navItem(p)));
        side.add(Box.createVerticalGlue());
        JTextArea foot=wrapping(AppText.NOT_AFFILIATED,ui(11),DIM);
        foot.setSize(new Dimension(172,Short.MAX_VALUE));
        JPanel footBox=new JPanel(new BorderLayout());footBox.setOpaque(false);footBox.setBorder(new EmptyBorder(12,18,12,18));
        footBox.add(foot);footBox.setMaximumSize(new Dimension(208,80));
        side.add(left(footBox));
        return side;
    }
    private static JComponent left(JComponent c){c.setAlignmentX(Component.LEFT_ALIGNMENT);return c;}
    private static JComponent group(String text){
        JLabel l=label(text.toUpperCase(Locale.ROOT),caps(11),DIM);l.setBorder(new EmptyBorder(16,18,5,18));return l;
    }
    private NavItem navItem(Page p){
        NavItem item=new NavItem(p.title,switch(p){
            case MODS->PageIcons.MODS;case DEVICES->PageIcons.DEVICES;case THEMES->PageIcons.THEMES;case FONTS->PageIcons.FONTS;
            case ICONS->PageIcons.ICONS;case MAPS->PageIcons.MAPS;case ERRORS->PageIcons.ERRORS;case SESSIONS->PageIcons.SESSIONS;
            default->PageIcons.SETTINGS;});
        // A Library entry with tabs opens the tab last open there (Installed the first time).
        item.addActionListener(e->{closeReader();activate(lastTab.getOrDefault(p,p));focusPage();});
        nav.put(p,item);return item;
    }

    /** A sidebar entry: the page's icon, the name and its count. The open page's row is highlighted and its icon's
     *  cable is in the accent; the others are muted. A fault shows on the icon whatever page is open: Errors' cables
     *  are red while something blocks Load, and Maps' cable is cut and red when its dot is. */
    private static final class NavItem extends JButton {
        private boolean active,fault;private String count="";private Color dot;
        private final PageIcons icon;
        NavItem(String text,PageIcons icon){
            super(text);this.icon=icon;setContentAreaFilled(false);setBorderPainted(false);setFocusPainted(false);setOpaque(false);setRolloverEnabled(true);
            setFont(ui(15));setHorizontalAlignment(LEFT);
        }
        void set(boolean active,String count,boolean fault){this.active=active;this.count=count;this.fault=fault;repaint();}
        /** A dot where the count goes (the Maps item: the installed Bitwig's map is missing or has an update); null hides it. */
        void dot(Color c){if(!Objects.equals(dot,c)){dot=c;repaint();}}
        @Override public Dimension getPreferredSize(){return new Dimension(208,34);}
        @Override public Dimension getMaximumSize(){return getPreferredSize();}
        @Override protected void paintComponent(Graphics gr){
            Graphics2D g=(Graphics2D)gr.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int x=8,w=getWidth()-16;
            if(active){g.setColor(HEAD);g.fillRect(x,0,w,getHeight());}
            if(PatchbayStyle.showsFocus(this)){g.setColor(ACCENT);g.drawRect(x,0,w-1,getHeight()-1);}
            int cy=getHeight()/2;
            boolean cut=icon==PageIcons.MAPS&&FAULT.equals(dot);
            // Guarded against the row behind it: the open row's highlight, else the sidebar.
            Color row=active?HEAD:PatchbayStyle.backdrop(this);
            Color ink=active||getModel().isRollover()?TEXT:MUTED;
            Color mark=readable(ink,row,ICON_MIN),cable=readable(fault||cut?FAULT:active?ACCENT:ink,row,ICON_MIN);
            (cut?PageIcons.MAPS_CUT:icon).paint(g,x+10,cy-8,16,mark,cable);
            g.setFont(getFont());FontMetrics fm=g.getFontMetrics();
            int base=(getHeight()-fm.getHeight())/2+fm.getAscent();
            g.setColor(readable(ink,row,TEXT_MIN));
            g.drawString(getText(),x+36,base);
            int right=x+w-10;
            if(!count.isEmpty()){
                g.setFont(ui(13));FontMetrics cm=g.getFontMetrics();
                g.setColor(readable(fault?FAULT:DIM,row,ICON_MIN));
                right-=cm.stringWidth(count);
                g.drawString(count,right,(getHeight()-cm.getHeight())/2+cm.getAscent());
                right-=8; // a dot beside a count sits to its left (Mods: updates waiting)
            }
            if(dot!=null){g.setColor(readable(dot,row,ICON_MIN));g.fillOval(right-8,cy-4,8,8);}
            g.dispose();
        }
    }

    /** The tab of Mods and of Devices last open: the sidebar entry opens it again. */
    private final Map<Page,Page> lastTab=new EnumMap<>(Page.class);
    private JTable table(Page p){
        return switch(p){case MODS->modsTable;case GET_MODS->getTable;case DEVICES->devicesTable;case GET_DEVICES->getDevicesTable;
            case MAPS->mapsTable;case ERRORS->errorsTable;case SESSIONS->sessionsTable;
            case THEMES,FONTS,ICONS->themePages(p).table;case GET_THEMES,GET_FONTS,GET_ICONS->themePages(p).getTable;default->null;};
    }
    private void activate(Page p){
        page=p;
        lastTab.put(p.nav(),p);
        if(p==Page.DEVICES||p==Page.GET_DEVICES)readDevices(null);
        if(themePages(p)!=null)readThemes(null);
        pageCards.show(pages,p.name());
        if(p==Page.SESSIONS)readSessions();
        if(p==Page.SETTINGS){settingsOpening=true;fillSettings();}
        updateNav();updateSelectionBar();updateErrorStrip();
        if(p!=Page.SETTINGS&&loaded)runToolChecks(null);
    }
    /** After a sidebar click, the page's list has the keyboard, as it would after Tab. */
    private void focusPage(){
        JComponent target=table(page);
        if(target!=null)target.requestFocusInWindow();
    }
    private void updateNav(){
        long blocking=st.allIssues.stream().filter(PackageInventory.Issue::blocking).count();
        long info=st.allIssues.stream().filter(i->i.severity()==PackageInventory.Severity.INFO).count();
        // Each Library kind with tabs: its installed count, and an accent dot while updates wait on Installed.
        for(Section s:LIBRARY)if(s.available()!=null){
            Counts c=counts(s.installed());
            nav.get(s.installed()).set(page.nav()==s.installed(),c.installed(),false);
            nav.get(s.installed()).dot(c.updates()>0?ACCENT:null);
        }
        updateTabs();
        nav.get(Page.MAPS).set(page==Page.MAPS,"",false);nav.get(Page.MAPS).dot(loaded?mapsDot():null);
        nav.get(Page.ERRORS).set(page==Page.ERRORS,blocking+info>0?String.valueOf(blocking+info):"",blocking>0);
        nav.get(Page.SESSIONS).set(page==Page.SESSIONS,sessionsModel.items.isEmpty()?"":String.valueOf(sessionsModel.items.size()),false);
        nav.get(Page.SETTINGS).set(page==Page.SETTINGS,"",false);
    }

    /** A page: its header strip, its control strip (if any), and its content. */
    private static JPanel page(String title,JLabel meta,JComponent controls,JComponent content){return page(title,meta,null,controls,content);}
    /** As above, with a tab strip (Installed, Available) between the header and the controls. */
    private static JPanel page(String title,JLabel meta,JComponent tabs,JComponent controls,JComponent content){
        JPanel p=new JPanel(new BorderLayout());p.setBackground(WELL);
        JPanel top=new JPanel(new BorderLayout());top.setBackground(WELL);
        JComponent header=pageHeader(title,meta),titleStrip=header;
        if(tabs!=null){
            JPanel both=new JPanel(new BorderLayout());both.setBackground(WELL);
            both.add(header,BorderLayout.NORTH);both.add(tabs,BorderLayout.CENTER);header=both;
        }
        top.add(header,BorderLayout.NORTH);
        if(controls!=null)top.add(controlStrip(controls),BorderLayout.CENTER);
        p.add(top,BorderLayout.NORTH);p.add(content,BorderLayout.CENTER);
        // Centred messages and status pages centre on the area below the title strip, tabs or not.
        p.putClientProperty(PAGE_HEADER,titleStrip);
        return p;
    }
    private static final String PAGE_HEADER=StatusPage.PAGE_HEADER;
    /**
     * Lays out one centred message (an empty list, Checking sources…) at the same place on every page: the middle
     * of the area between the page's header and the page's bottom, whatever toolbar sits above the list or panel
     * below it. Kept inside its own panel when that is too small.
     */
    private static final class PageCentre implements LayoutManager {
        @Override public void addLayoutComponent(String n,Component c){}
        @Override public void removeLayoutComponent(Component c){}
        @Override public Dimension preferredLayoutSize(Container c){return c.getComponentCount()==0?new Dimension():c.getComponent(0).getPreferredSize();}
        @Override public Dimension minimumLayoutSize(Container c){return new Dimension();}
        @Override public void layoutContainer(Container c){
            if(c.getComponentCount()==0)return;
            Component child=c.getComponent(0);
            Dimension d=child.getPreferredSize();
            int w=Math.min(d.width,c.getWidth()),h=Math.min(d.height,c.getHeight());
            double centre=c.getHeight()/2.0;
            for(Container a=c.getParent();a!=null;a=a.getParent()){
                if(a instanceof JComponent j&&j.getClientProperty(PAGE_HEADER) instanceof Component header){
                    int top=SwingUtilities.convertPoint(header,0,header.getHeight(),c).y;
                    int bottom=SwingUtilities.convertPoint(a,0,a.getHeight(),c).y;
                    centre=(top+bottom)/2.0;
                    break;
                }
            }
            int y=(int)Math.round(centre-h/2.0);
            y=Math.max(0,Math.min(y,c.getHeight()-h));
            child.setBounds((c.getWidth()-w)/2,y,w,h);
        }
    }
    /** The Installed and Available tabs of Mods or Devices: each page has its own strip, the open tab underlined
     *  in the accent. Installed shows the count and, while updates wait, a pill with how many. */
    private final class TabStrip extends JPanel {
        final TabButton installed,available;
        TabStrip(Page here,Page installedPage,Page availablePage){
            super(new FlowLayout(FlowLayout.LEFT,0,0));
            setBackground(WELL);setBorder(new CompoundBorder(new MatteBorder(0,0,1,0,LINE),new EmptyBorder(0,10,0,10)));
            installed=new TabButton("Installed",here==installedPage);available=new TabButton("Available",here==availablePage);
            installed.addActionListener(e->{if(page!=installedPage){activate(installedPage);focusPage();}});
            available.addActionListener(e->{if(page!=availablePage){activate(availablePage);focusPage();}});
            add(installed);add(available);
        }
    }
    private static final class TabButton extends JButton {
        private final boolean open;private String count="";private int pill;
        TabButton(String text,boolean open){
            super(text);this.open=open;setContentAreaFilled(false);setBorderPainted(false);setFocusPainted(false);setOpaque(false);setRolloverEnabled(true);
            setFont(ui(14));getAccessibleContext().setAccessibleName(text+" tab");
        }
        void set(String count,int pill){if(!count.equals(this.count)||pill!=this.pill){this.count=count;this.pill=pill;revalidate();repaint();}}
        @Override public Dimension getPreferredSize(){
            FontMetrics fm=getFontMetrics(getFont()),cm=getFontMetrics(ui(12));
            int w=12+fm.stringWidth(getText())+(count.isEmpty()?0:8+cm.stringWidth(count))+(pill>0?8+pillWidth(cm):0)+12;
            return new Dimension(w,38);
        }
        private int pillWidth(FontMetrics cm){return Math.max(18,cm.stringWidth(String.valueOf(pill))+12);}
        @Override protected void paintComponent(Graphics gr){
            Graphics2D g=(Graphics2D)gr.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setFont(getFont());FontMetrics fm=g.getFontMetrics();
            int base=(getHeight()-fm.getHeight())/2+fm.getAscent(),x=12;
            g.setColor(open||getModel().isRollover()?TEXT:MUTED);g.drawString(getText(),x,base);x+=fm.stringWidth(getText());
            g.setFont(ui(12));FontMetrics cm=g.getFontMetrics();
            if(!count.isEmpty()){x+=8;g.setColor(DIM);g.drawString(count,x,base);x+=cm.stringWidth(count);}
            if(pill>0){
                x+=8;int pw=pillWidth(cm),ph=16,py=(getHeight()-ph)/2;
                g.setColor(ACCENT);g.fillRoundRect(x,py,pw,ph,ph,ph);
                g.setColor(ACCENT_INK);g.setFont(semibold(11));FontMetrics pm=g.getFontMetrics();
                String n=String.valueOf(pill);g.drawString(n,x+(pw-pm.stringWidth(n))/2,py+(ph-pm.getHeight())/2+pm.getAscent());
            }
            if(open){g.setColor(ACCENT);g.fillRect(0,getHeight()-2,getWidth(),2);}
            if(PatchbayStyle.showsFocus(this)){g.setColor(ACCENT);g.drawRect(0,0,getWidth()-1,getHeight()-3);}
            g.dispose();
        }
    }
    private TabStrip tabStrip(Page here){
        Section s=section(here);
        TabStrip t=new TabStrip(here,s.installed(),s.available());
        tabs.put(here,t);return t;
    }
    /** A Library kind's counts: installed ("" while not known), updates waiting, offered ("" for none). */
    private record Counts(String installed,long updates,String available){}
    private Counts counts(Page section){
        return switch(section){
            case MODS->new Counts(loaded?String.valueOf(st.snapshot.entries().size()):"",updatesAvailable(),getRows.isEmpty()?"":String.valueOf(getRows.size()));
            case DEVICES->new Counts(found.isEmpty()?"":String.valueOf(found.size()),deviceUpdates(),deviceRows.isEmpty()?"":String.valueOf(deviceRows.size()));
            case THEMES,FONTS,ICONS->{
                ThemePages t=themePages(section);int n=t.found().size(),a=t.rows().size();
                yield new Counts(n==0?"":String.valueOf(n),t.updates(),a==0?"":String.valueOf(a));
            }
            default->new Counts("",0,"");
        };
    }
    /** The tabs' counts: Installed with its pill of updates, Available with how many are offered. */
    private void updateTabs(){
        for(var e:tabs.entrySet()){
            Counts c=counts(e.getKey().nav());
            e.getValue().installed.set(c.installed(),(int)c.updates());
            e.getValue().available.set(c.available(),0);
        }
    }
    /** A Library page, as every kind's: the header, the Installed and Available tabs, the toolbar (the search and
     *  filters on the left, the actions on the right) and the list. */
    private JPanel libraryPage(Page here,JLabel meta,List<? extends Component> filters,List<? extends Component> actions,JComponent content){
        List<Component> bar=new ArrayList<>(filters);bar.add(null);bar.addAll(actions);
        return page(here.title,meta,tabStrip(here),row(bar.toArray(new Component[0])),content);
    }
    /** Install from Link…, as every kind asks: {@code what} the link may be, {@code then} what happens to it. Null when cancelled. */
    private String askForLink(String what,String kindPlural){
        String pasted=PromptDialog.input(frame,"Install from Link","Paste the address of "+what+". "
            +kindPlural+" from a link get no updates; installing from a new link replaces them.","","Install");
        return pasted==null||pasted.isBlank()?null:pasted.strip();
    }
    /** A page's empty state: its icon, a headline and one line, using the whole page ({@link StatusPage}). */
    private static JComponent empty(PageIcons icon,String title,String detail){return new StatusPage(icon,title,detail);}

    // =====================================================================================
    // Lists
    // =====================================================================================
    /** A list: 30 px rows on the well, hairlines between them, the selected row tinted. Enter
     *  selects the highlighted row, Esc clears the selection; the selection is what the bar shows. */
    private final class ListTable extends JTable {
        /** In keyboard mode, the row the keyboard is on is outlined (the highlight alone shows a click's selection). */
        @Override protected void paintComponent(Graphics gr){
            super.paintComponent(gr);
            int lead=getSelectionModel().getLeadSelectionIndex();
            if(!PatchbayStyle.showsFocus(this)||lead<0||lead>=getRowCount())return;
            Rectangle r=getCellRect(lead,0,true);
            Graphics2D g=(Graphics2D)gr.create();g.setColor(ACCENT);g.drawRect(0,r.y,getWidth()-1,r.height-1);g.dispose();
        }
        /** Columns whose cell isn't a click on the row: the tick column ticks. */
        int tickColumn=-1;
        Consumer<Integer> onTick;
        /** A column whose cell may show a small button (Update): a press on it runs {@code onAction} for the row. */
        int actionColumn=-1;
        Consumer<Integer> onAction;
        java.util.function.IntPredicate hasAction=r->false;
        /** When set, the tick column starts with a star button this wide: a press there stars the row. */
        Consumer<Integer> onStar;
        int starWidth=0;
        /** When set, the tick column's header holds a tick box for the whole list: its state (0 none ticked,
         *  1 some, 2 all), what a click or Space does, its left edge (as the rows' tick boxes), its tooltip, and
         *  whether it can be used now. */
        java.util.function.IntSupplier headerTick;
        Runnable onHeaderTick;
        int headerTickX;
        java.util.function.Supplier<String> headerTickTip;
        java.util.function.BooleanSupplier headerTickEnabled=()->true;
        private boolean overHeaderTick(MouseEvent e){
            JTableHeader h=getTableHeader();
            if(headerTick==null||h.columnAtPoint(e.getPoint())!=tickColumn)return false;
            int x=e.getX()-h.getHeaderRect(tickColumn).x;
            return x>=headerTickX-4&&x<=headerTickX+19;
        }
        /** Sets up the header tick box: focusable, Space toggles it, a tooltip over it. */
        void headerTick(java.util.function.IntSupplier state,Runnable toggle,int x,java.util.function.Supplier<String> tip,java.util.function.BooleanSupplier enabled){
            headerTick=state;onHeaderTick=toggle;headerTickX=x;headerTickTip=tip;headerTickEnabled=enabled;
            JTableHeader h=getTableHeader();
            h.setFocusable(true);
            h.getInputMap(JComponent.WHEN_FOCUSED).put(KeyStroke.getKeyStroke(KeyEvent.VK_SPACE,0),"tickAll");
            h.getActionMap().put("tickAll",new AbstractAction(){@Override public void actionPerformed(ActionEvent e){if(headerTickEnabled.getAsBoolean()){onHeaderTick.run();}h.repaint();}});
            h.addFocusListener(new FocusAdapter(){
                @Override public void focusGained(FocusEvent e){h.repaint();}
                @Override public void focusLost(FocusEvent e){h.repaint();}
            });
            h.addMouseMotionListener(new MouseMotionAdapter(){
                @Override public void mouseMoved(MouseEvent e){h.setToolTipText(overHeaderTick(e)?headerTickTip.get():null);}
            });
        }
        ListTable(TableModel model){
            super(model);
            setRowHeight(30);setShowGrid(false);setIntercellSpacing(new Dimension(0,0));
            setFillsViewportHeight(true);setBackground(WELL);setForeground(TEXT);
            setSelectionBackground(ACCENT_SEL);setSelectionForeground(TEXT);
            setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
            setAutoResizeMode(JTable.AUTO_RESIZE_SUBSEQUENT_COLUMNS);
            JTableHeader h=getTableHeader();
            h.setReorderingAllowed(false);h.setResizingAllowed(true);
            h.setPreferredSize(new Dimension(10,26));
            h.setDefaultRenderer((t,v,s,f,r,c)->{
                if(c==tickColumn&&headerTick!=null){
                    int state=headerTick.getAsInt();boolean on=headerTickEnabled.getAsBoolean(),focus=PatchbayStyle.showsFocus(getTableHeader());
                    JComponent box=new JComponent(){
                        @Override protected void paintComponent(Graphics gr){
                            Graphics2D g=(Graphics2D)gr;
                            g.setColor(FRAME);g.fillRect(0,0,getWidth(),getHeight());
                            g.setColor(SHADOW);g.fillRect(0,getHeight()-1,getWidth(),1);
                            int y=(getHeight()-1-15)/2;
                            if(state==1)paintMixedTick(g,headerTickX,y,on,focus);
                            else paintTick(g,headerTickX,y,state==2,false,on,focus);
                        }
                    };
                    box.setBorder(draggable(c)?DIVIDER:null);
                    return box;
                }
                JLabel l=label(String.valueOf(v).toUpperCase(Locale.ROOT),caps(11),MUTED);
                l.setOpaque(true);l.setBackground(FRAME);
                Border pad=new EmptyBorder(0,inset(t,c),0,12); // every column's text starts the same way in from its edge
                if(draggable(c))pad=new CompoundBorder(DIVIDER,pad);
                l.setBorder(new CompoundBorder(new MatteBorder(0,0,1,0,SHADOW),pad));
                return l;
            });
            h.setBackground(FRAME);
            h.addMouseListener(new MouseAdapter(){
                @Override public void mouseReleased(MouseEvent e){if(dragged){dragged=false;saveWidths();}}
                @Override public void mousePressed(MouseEvent e){
                    if(SwingUtilities.isLeftMouseButton(e)&&overHeaderTick(e)&&headerTickEnabled.getAsBoolean()){
                        getTableHeader().requestFocusInWindow();onHeaderTick.run();getTableHeader().repaint();
                    }
                }
                @Override public void mouseClicked(MouseEvent e){
                    if(e.getClickCount()!=2||!SwingUtilities.isLeftMouseButton(e)||spec==null)return;
                    int edge=0;
                    for(int i=0;i<getColumnCount();i++){
                        edge+=getColumnModel().getColumn(i).getWidth();
                        if(Math.abs(e.getX()-edge)<=4&&draggable(i)){resetColumn(i);return;}
                    }
                }
            });
            model.addTableModelListener(e->{if(spec!=null){fitsStale=true;revalidate();repaint();}});
            InputMap in=getInputMap(WHEN_ANCESTOR_OF_FOCUSED_COMPONENT);
            in.put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER,0),"pick");
            in.put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE,0),"unpick");
            in.put(KeyStroke.getKeyStroke(KeyEvent.VK_SPACE,0),"tick");
            in.put(KeyStroke.getKeyStroke(KeyEvent.VK_TAB,0),"none");
            in.put(KeyStroke.getKeyStroke(KeyEvent.VK_TAB,InputEvent.SHIFT_DOWN_MASK),"none");
            setFocusTraversalKeys(KeyboardFocusManager.FORWARD_TRAVERSAL_KEYS,null);
            setFocusTraversalKeys(KeyboardFocusManager.BACKWARD_TRAVERSAL_KEYS,null);
            getActionMap().put("pick",new AbstractAction(){@Override public void actionPerformed(ActionEvent e){
                if(getRowCount()==0)return;
                int row=getSelectedRow();
                if(row<0){row=Math.max(0,Math.min(getRowCount()-1,getSelectionModel().getLeadSelectionIndex()));setRowSelectionInterval(row,row);}
            }});
            getActionMap().put("unpick",new AbstractAction(){@Override public void actionPerformed(ActionEvent e){if(barExpanded)toggleBar(false);else clearSelection();}});
            getActionMap().put("tick",new AbstractAction(){@Override public void actionPerformed(ActionEvent e){
                int row=getSelectedRow();if(row<0)row=getSelectionModel().getLeadSelectionIndex();
                if(onTick!=null&&row>=0&&row<getRowCount())onTick.accept(row);
            }});
        }
        /** A press on the tick box only ticks; a plain press on the selected row, or below the last
         *  row, clears the selection (Ctrl/Cmd+click does too, as Swing does). */
        @Override protected void processMouseEvent(MouseEvent e){
            if(e.getID()==MouseEvent.MOUSE_PRESSED)swallowRelease=false;
            if(e.getID()==MouseEvent.MOUSE_PRESSED&&SwingUtilities.isLeftMouseButton(e)){
                int row=rowAtPoint(e.getPoint()),col=columnAtPoint(e.getPoint());
                boolean plain=(e.getModifiersEx()&(InputEvent.SHIFT_DOWN_MASK|InputEvent.CTRL_DOWN_MASK|InputEvent.META_DOWN_MASK|InputEvent.ALT_DOWN_MASK))==0;
                if(actionColumn>=0&&row>=0&&col==actionColumn&&onAction!=null&&hasAction.test(row)){
                    onAction.accept(row);requestFocusInWindow();e.consume();swallowRelease=true;return;
                }
                if(tickColumn>=0&&row>=0&&col==tickColumn){
                    boolean onStarButton=onStar!=null&&e.getX()-getCellRect(row,col,true).x<starWidth;
                    if(onStarButton)onStar.accept(row);else if(onTick!=null)onTick.accept(row);
                    requestFocusInWindow();e.consume();return;
                }
                if(row<0||(plain&&isRowSelected(row))){
                    clearSelection();requestFocusInWindow();e.consume();swallowRelease=true;return;
                }
            }
            // The release and click that end a press which deselected stay ours, so Swing doesn't select again.
            if(swallowRelease&&(e.getID()==MouseEvent.MOUSE_RELEASED||e.getID()==MouseEvent.MOUSE_CLICKED)){e.consume();return;}
            super.processMouseEvent(e);
        }
        private boolean swallowRelease;
        @Override public boolean isCellEditable(int r,int c){return false;}

        // ---- Columns: fixed, fitted to their content, or filling what is left -------------------
        // A FIT column is as wide as its widest entry (or header) plus padding, up to FIT_MAX, worked
        // out again whenever the list changes; FILL columns share the remaining width, so they take
        // the slack when the window is resized. Every divider between two columns that aren't fixed
        // can be dragged: it moves only that divider, so the columns either side of it give and
        // take the width. The widths are remembered per user (ui.columns.<list>), and a double-click
        // on a divider fits its columns again. Between two FILL columns the divider moves their split.
        static final int FIT=0,FILL=-1;
        /** A column whose header and cells start right at its edge (no CELL_INSET), or -1. */
        int flushColumn=-1;
        /** A FIT column fitted to its whole widest entry, past FIT_MAX (the list's names), or -1. */
        int nameColumn=-1;
        private static final int MIN=48,FILL_MIN=160,FIT_MAX=260;
        private String listKey;
        /** Per column: a width (fixed), FIT, or a negative fill weight. */
        private int[] spec,fit,laid;
        private final Map<Integer,Integer> user=new HashMap<>();
        private int split=-1;              // percent of the fill space for the first of two FILL columns
        private boolean fitsStale=true,dragged;

        /** Sets how the columns size, and reads the widths the user dragged before. */
        void columns(String key,int... spec){
            // Widths saved before every divider moved its own two columns are left behind ("@2").
            this.listKey=key+"@2";this.spec=spec.clone();fit=new int[spec.length];
            for(int i=0;i<spec.length;i++)getColumnModel().getColumn(i).setResizable(draggable(i));
            for(String part:service.config().columnWidths(listKey).split(",")){
                String[] kv=part.split(":");
                if(kv.length!=2)continue;
                try{
                    int v=Integer.parseInt(kv[1].strip());
                    if("split".equals(kv[0].strip()))split=Math.max(10,Math.min(90,v));
                    else{int c=Integer.parseInt(kv[0].strip());if(c>=0&&c<spec.length&&spec[c]==FIT)user.put(c,Math.max(MIN,v));}
                }catch(NumberFormatException ignored){}
            }
            fitsStale=true;revalidate();
        }
        private boolean draggable(int col){
            return spec!=null&&col>=0&&col<spec.length-1&&spec[col]<=0&&spec[col+1]<=0;
        }
        private List<Integer> fills(){List<Integer> f=new ArrayList<>();for(int i=0;i<spec.length;i++)if(spec[i]<0)f.add(i);return f;}

        private void refit(){
            fitsStale=false;
            for(int c=0;c<spec.length;c++){
                if(spec[c]!=FIT)continue;
                // A table without a header (the Sources list) fits its cells only.
                int w=getTableHeader()==null?0:getTableHeader().getDefaultRenderer()
                    .getTableCellRendererComponent(this,getColumnName(c),false,false,-1,c).getPreferredSize().width+8;
                for(int r=0;r<getRowCount();r++){
                    Component cell=getCellRenderer(r,c).getTableCellRendererComponent(this,getValueAt(r,c),false,false,r,c);
                    if(cell instanceof Cell x)w=Math.max(w,x.naturalWidth());
                }
                fit[c]=Math.max(MIN,c==nameColumn?w:Math.min(FIT_MAX,w));
            }
        }

        @Override public void doLayout(){
            if(spec==null||spec.length!=getColumnCount()){super.doLayout();return;}
            if(fitsStale)refit();
            int n=spec.length,total=getWidth();
            List<Integer> fills=fills();
            TableColumn resizing=getTableHeader()==null?null:getTableHeader().getResizingColumn();
            if(resizing!=null&&laid!=null)followDrag(resizing.getModelIndex(),resizing.getWidth(),fills,total);
            int[] w=new int[n];int others=0;
            for(int i=0;i<n;i++){
                if(spec[i]>0)w[i]=spec[i];
                else if(spec[i]==FIT)w[i]=user.getOrDefault(i,fit[i]);
                if(spec[i]>=0)others+=w[i];
            }
            int need=FILL_MIN*fills.size(),space=total-others;
            if(space<need){
                // Too narrow: the fitted columns give up width (down to MIN) before the text column does.
                int give=0;for(int i=0;i<n;i++)if(spec[i]==FIT)give+=w[i]-MIN;
                int cut=Math.min(give,need-space);
                for(int i=0;i<n&&give>0;i++)if(spec[i]==FIT){int c=(int)((long)cut*(w[i]-MIN)/give);w[i]-=c;others-=c;}
                space=total-others;
            }
            space=Math.max(0,space);
            if(fills.size()==2&&split>0){
                w[fills.get(0)]=space*split/100;w[fills.get(1)]=space-w[fills.get(0)];
            }else if(!fills.isEmpty()){
                int weights=0;for(int f:fills)weights-=spec[f];
                int left=space;
                for(int k=0;k<fills.size();k++){int f=fills.get(k);w[f]=k==fills.size()-1?left:space*(-spec[f])/weights;left-=w[f];}
            }
            for(int i=0;i<n;i++){
                TableColumn c=getColumnModel().getColumn(i);
                c.setMinWidth(0);c.setMaxWidth(Integer.MAX_VALUE);
                if(c.getPreferredWidth()!=w[i])c.setPreferredWidth(w[i]);
                if(c.getWidth()!=w[i])c.setWidth(w[i]);
            }
            laid=w;
        }
        /** The header is dragging column {@code i}'s right edge to {@code width}. */
        private void followDrag(int i,int width,List<Integer> fills,int total){
            int delta=width-laid[i];
            if(delta==0||!draggable(i))return;
            // Only this divider moves: the column after it gives or takes what this one gains or loses.
            int minA=spec[i]<0?FILL_MIN:MIN,minB=spec[i+1]<0?FILL_MIN:MIN;
            int a=laid[i]+delta,b=laid[i+1]-delta;
            if(a<minA){b-=minA-a;a=minA;}
            if(b<minB){a-=minB-b;b=minB;}
            if(a<minA)return; // both at their narrowest
            if(spec[i]<0&&spec[i+1]<0&&fills.size()==2){
                int pair=a+b;
                if(pair>0)split=Math.max(10,Math.min(90,a*100/pair));
            }else{
                if(spec[i]==FIT)user.put(i,a);
                if(spec[i+1]==FIT)user.put(i+1,b);
                // A FILL column beside a FIT one takes the rest by itself; between a FILL column and
                // another FILL column further on, the FIT one's change comes out of every FILL column.
            }
            dragged=true;
        }
        private void resetColumn(int i){
            if(spec[i]==FIT)user.remove(i);
            if(spec[i+1]==FIT)user.remove(i+1);
            if(spec[i]<0&&spec[i+1]<0)split=-1;
            saveWidths();revalidate();repaint();getTableHeader().repaint();
        }
        private void saveWidths(){
            List<String> parts=new ArrayList<>();
            new TreeMap<>(user).forEach((c,v)->parts.add(c+":"+v));
            if(split>0)parts.add("split:"+split);
            service.config().setColumnWidths(listKey,String.join(",",parts));
            try{service.config().save();}catch(IOException ex){setStatus("The column widths couldn't be saved: "+ex.getMessage());}
        }
    }
    /** A short hairline on a header cell's right edge: the divider that can be dragged. */
    private static final Border DIVIDER=new Border(){
        @Override public void paintBorder(Component c,Graphics g,int x,int y,int w,int h){g.setColor(LINE);g.fillRect(x+w-1,y+(h-12)/2,1,12);}
        @Override public Insets getBorderInsets(Component c){return new Insets(0,0,0,0);}
        @Override public boolean isBorderOpaque(){return false;}
    };

    /** Rows of items with as many columns as names; the text comes from the page's renderer. */
    private static final class SimpleModel<T> extends AbstractTableModel {
        final String[] names;List<T> items=List.of();
        SimpleModel(String... names){this.names=names;}
        void set(List<T> list){items=List.copyOf(list);fireTableDataChanged();}
        T get(int row){return items.get(row);}
        @Override public int getRowCount(){return items.size();}
        @Override public int getColumnCount(){return names.length;}
        @Override public String getColumnName(int c){return names[c];}
        @Override public Object getValueAt(int r,int c){return items.get(r);}
    }

    /** One cell: one or two runs of text (each in its own colour and font), cut with "…" to fit. */
    /** How far a column's text (header and cells) starts in from the column's left edge: the same for every column. */
    static final int CELL_INSET=14;
    /** A column's left inset: CELL_INSET, except the one column a list sets flush (Installed Mods' Name, which
     *  follows the star and tick columns and would sit too far from them). */
    static int inset(JTable t,int col){return t instanceof ListTable l&&l.flushColumn==col?0:CELL_INSET;}
    private static final class Cell extends JComponent implements TableCellRenderer {
        String a="",b="";Color ca=TEXT,cb=MUTED,bg=WELL;Font fa=ui(14),fb=ui(14);int pad=0;
        boolean tick,ticked,fault,tickEnabled=true,star;Color dot;
        /** A small button in the cell (a row's Update), or null; greyed when not {@code buttonEnabled}. */
        String button;boolean buttonEnabled=true;
        /** The favourite button before the tick box: 0 none, 1 not a favourite (quiet), 2 a favourite (filled). */
        int starButton;
        interface Styler{void style(Cell c,int row,int col);}
        private final Styler styler;
        Cell(Styler styler){this.styler=styler;}
        @Override public Component getTableCellRendererComponent(JTable t,Object v,boolean sel,boolean focus,int row,int col){
            a="";b="";ca=TEXT;cb=MUTED;fa=ui(14);fb=ui(13);pad=inset(t,col);tick=false;fault=false;dot=null;tickEnabled=true;star=false;starButton=0;button=null;buttonEnabled=true;
            bg=sel?ACCENT_SEL:WELL;
            styler.style(this,row,col);
            if(sel)bg=ACCENT_SEL;
            return this;
        }
        /** The width that shows this cell's text uncut. */
        int naturalWidth(){
            if(button!=null)return pad+getFontMetrics(ui(12)).stringWidth(button)+20+12;
            if(tick||dot!=null)return 0;
            int w=pad+12+4;
            if(!a.isEmpty())w+=textWidth(fa,a);
            if(!b.isEmpty())w+=textWidth(fb,b);
            if(star)w+=STAR_GAP+STAR_SIZE;
            return w;
        }
        /** The width text paints at on this screen: measured with the screen's scale, as painting is (unscaled
         *  metrics come out narrower on a scaled screen, which cut fitted names short). */
        private static int textWidth(Font f,String s){
            java.awt.geom.AffineTransform tx;
            try{tx=GraphicsEnvironment.getLocalGraphicsEnvironment().getDefaultScreenDevice().getDefaultConfiguration().getDefaultTransform();}
            catch(RuntimeException none){tx=new java.awt.geom.AffineTransform();}
            java.awt.font.FontRenderContext frc=new java.awt.font.FontRenderContext(tx,RenderingHints.VALUE_TEXT_ANTIALIAS_ON,RenderingHints.VALUE_FRACTIONALMETRICS_DEFAULT);
            return (int)Math.ceil(f.getStringBounds(s,frc).getWidth())+1;
        }
        @Override protected void paintComponent(Graphics gr){
            Graphics2D g=(Graphics2D)gr.create();
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setColor(bg);g.fillRect(0,0,getWidth(),getHeight());
            g.setColor(HAIR);g.fillRect(0,getHeight()-1,getWidth(),1);
            if(tick){
                int tx=16;
                if(starButton>0){
                    int y=(getHeight()-1-STAR_BUTTON)/2;
                    if(starButton==2)paintStar(g,STAR_X,y,STAR_BUTTON,ACCENT);else paintStarOutline(g,STAR_X,y,STAR_BUTTON,DIM);
                    tx=STAR_X+STAR_BUTTON+STAR_TO_TICK;
                }
                paintTick(g,tx,(getHeight()-15)/2,ticked,fault,tickEnabled,false);g.dispose();return;
            }
            if(dot!=null){
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(dot);g.fillOval(14,getHeight()/2-3,7,7);g.dispose();return;
            }
            if(button!=null){
                g.setFont(ui(12));FontMetrics bm=g.getFontMetrics();
                int bw=bm.stringWidth(button)+20,bh=22,bx=pad,by=(getHeight()-1-bh)/2;
                g.setColor(CONTROL);g.fillRect(bx,by,bw,bh);g.setColor(LINE);g.drawRect(bx,by,bw-1,bh-1);
                g.setColor(buttonEnabled?TEXT:DIM);g.drawString(button,bx+10,by+(bh-bm.getHeight())/2+bm.getAscent());
                g.dispose();return;
            }
            int x=pad,limit=getWidth()-12;
            g.setFont(fa);FontMetrics fm=g.getFontMetrics();
            int base=(getHeight()-1-fm.getHeight())/2+fm.getAscent();
            if(star)limit-=STAR_GAP+STAR_SIZE;
            x=draw(g,a,ca,fa,x,base,limit);
            if(!b.isEmpty())x=draw(g,b,cb,fb,x,base,limit);
            if(star)paintStar(g,x+STAR_GAP,(getHeight()-1-STAR_SIZE)/2,STAR_SIZE,ACCENT);
            g.dispose();
        }
        private static int draw(Graphics2D g,String s,Color c,Font f,int x,int base,int limit){
            if(s.isEmpty()||x>=limit)return x;
            g.setFont(f);g.setColor(c);FontMetrics fm=g.getFontMetrics();
            if(x+fm.stringWidth(s)>limit){
                String dots="…";int n=s.length();
                while(n>0&&x+fm.stringWidth(s.substring(0,n))+fm.stringWidth(dots)>limit)n--;
                s=s.substring(0,n).stripTrailing()+dots;
            }
            g.drawString(s,x,base);
            return x+fm.stringWidth(s);
        }
    }

    // =====================================================================================
    // Mods
    // =====================================================================================
    private final class ModsModel extends AbstractTableModel {
        List<PackageInventory.Entry> rows=List.of();
        void set(List<PackageInventory.Entry> list){rows=List.copyOf(list);fireTableDataChanged();}
        PackageInventory.Entry get(int r){return rows.get(r);}
        @Override public int getRowCount(){return rows.size();}
        @Override public int getColumnCount(){return 6;}
        @Override public String getColumnName(int c){return new String[]{"","Name","Description","Version","Author",""}[c];}
        @Override public Object getValueAt(int r,int c){return rows.get(r);}
    }

    private JComponent buildModsPage(){
        modsTable.tickColumn=0;
        modsTable.flushColumn=1; // Name sits close to the ticks, as before the shared inset
        modsTable.nameColumn=1;
        modsTable.onTick=row->{PackageInventory.Entry e=modsModel.get(row);changeTick(e,!ticked(e));};
        modsTable.onStar=row->toggleFavourite(modsModel.get(row));
        modsTable.starWidth=STAR_X+STAR_BUTTON+STAR_TO_TICK/2;
        modsTable.setDefaultRenderer(Object.class,new Cell((c,row,col)->styleMod(c,modsModel.get(row),col)));
        modsTable.columns("mods",STAR_X+STAR_BUTTON+STAR_TO_TICK+15+15,ListTable.FIT,ListTable.FILL,ListTable.FIT,ListTable.FIT,ListTable.FIT);
        // A row with an update from its source has an Update button at its end.
        modsTable.actionColumn=5;
        modsTable.hasAction=row->updateRow(modsModel.get(row))!=null;
        modsTable.onAction=row->{Sources.Row u=updateRow(modsModel.get(row));if(u!=null&&!busy)installRows(List.of(u));};
        modsTable.getSelectionModel().addListSelectionListener(e->{
            if(e.getValueIsAdjusting())return;
            int row=modsTable.getSelectedRow();
            selectedMod=row<0?null:modsModel.get(row).key();
            updateSelectionBar();
        });
        modsTable.getAccessibleContext().setAccessibleDescription("Installed mods. Space ticks the highlighted mod; Enter shows its options; Escape hides them.");
        search.getDocument().addDocumentListener(new DocumentListener(){
            public void insertUpdate(DocumentEvent e){fillMods();}public void removeUpdate(DocumentEvent e){fillMods();}public void changedUpdate(DocumentEvent e){fillMods();}
        });
        search.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_DOWN,0),"to-list");
        search.getActionMap().put("to-list",new AbstractAction(){@Override public void actionPerformed(ActionEvent e){modsTable.requestFocusInWindow();}});
        search.setMaximumSize(new Dimension(250,CONTROL_HEIGHT));
        // Wide enough for its longest choice with the arrow ("Disabled" was cut short).
        Dimension showSize=new Dimension(show.getPreferredSize().width+18,CONTROL_HEIGHT);
        show.setPreferredSize(showSize);show.setMaximumSize(showSize);
        show.setSelectedItem(service.config().modsShow());
        if(show.getSelectedIndex()<0)show.setSelectedIndex(0);
        show.addActionListener(e->{
            service.config().setModsShow(String.valueOf(show.getSelectedItem()));
            try{service.config().save();}catch(IOException ex){setStatus("The view couldn't be saved: "+ex.getMessage());}
            fillMods();
        });
        // The header's tick box ticks or unticks every mod, as the rows' boxes do one mod.
        modsTable.headerTick(this::allTicksState,this::toggleAll,STAR_X+STAR_BUTTON+STAR_TO_TICK,
            ()->allTicksState()==2?"Untick all":"Tick all",()->!busy&&loaded);
        refresh.addActionListener(e->{readEverything(false);setStatus("Mods and maps read again.");});
        addMod.addActionListener(e->chooseMods());
        modLink.addActionListener(e->installModLink());
        modsUpdateAll.addActionListener(e->installRows(getRows.stream().filter(r->r.kind()==Sources.Kind.UPDATE).toList()));
        modsUpdateAll.setVisible(false);
        installModMenu();
        modsContent.setBackground(WELL);
        modsContent.add(scroll(modsTable,WELL),"list");
        modsContent.add(empty(PageIcons.MODS,"No mods yet","Available lists your sources' mods; Install from File… adds one from this computer."),"empty");
        return libraryPage(Page.MODS,modsMeta,List.of(search,label("Show",ui(13),MUTED),show),List.of(refresh,addMod,modLink,modsUpdateAll),modsContent);
    }
    private boolean ticked(PackageInventory.Entry e){return st.ticked(e);}
    private boolean isDisabled(PackageInventory.Entry e){return st.isDisabled(e);}
    private List<PackageInventory.Entry> modEntries(){return st.modEntries();}
    private static String areaKey(PackageInventory.Entry e){return e.area().toLowerCase(Locale.ROOT);}

    private static final int STAR_SIZE=11,STAR_GAP=7;
    /** The favourite button in a mod's row: its size, left edge, and the gap to the tick box. */
    private static final int STAR_BUTTON=13,STAR_X=13,STAR_TO_TICK=10;
    /** The quiet star of a mod that isn't a favourite: the same star, outlined. */
    private static void paintStarOutline(Graphics2D g,int x,int y,int size,Color color){
        Graphics2D s=(Graphics2D)g.create();
        s.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        s.setColor(color);s.setStroke(new BasicStroke(1.1f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));s.draw(starPath(x,y,size));s.dispose();
    }
    private static java.awt.geom.Path2D.Double starPath(int x,int y,int size){
        java.awt.geom.Path2D.Double p=new java.awt.geom.Path2D.Double();
        double cx=x+size/2.0,cy=y+size/2.0+0.5,outer=size/2.0,inner=outer*0.45;
        for(int i=0;i<10;i++){
            double r=i%2==0?outer:inner,angle=-Math.PI/2+i*Math.PI/5;
            double px=cx+r*Math.cos(angle),py=cy+r*Math.sin(angle);
            if(i==0)p.moveTo(px,py);else p.lineTo(px,py);
        }
        p.closePath();
        return p;
    }
    /** A filled five-pointed star, drawn (not a font glyph, which the bundled fonts may lack). */
    private static void paintStar(Graphics2D g,int x,int y,int size,Color color){
        Graphics2D s=(Graphics2D)g.create();
        s.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        s.setColor(color);s.fill(starPath(x,y,size));s.dispose();
    }
    private boolean isFavourite(PackageInventory.Entry e){return e.id!=null&&favourites.contains(e.id);}
    private void toggleFavourite(PackageInventory.Entry e){
        if(e.id==null)return;
        boolean now=!favourites.remove(e.id);
        if(now)favourites.add(e.id);
        service.config().setFavouriteMods(favourites);
        try{service.config().save();}catch(IOException ex){setStatus("The favourites couldn't be saved: "+ex.getMessage());}
        fillMods();updateSelectionBar();
        setStatus(now?e.name+" is a favourite: choose Favourites in Show to list only favourites.":e.name+" is no longer a favourite.");
    }

    private void styleMod(Cell c,PackageInventory.Entry e,int col){
        if(col==0&&e.id!=null)c.starButton=isFavourite(e)?2:1;
        if(isDisabled(e)){styleDisabledMod(c,e,col);return;}
        boolean on=ticked(e),na=e.unavailable!=null;
        boolean fault=flagged(e);
        if(fault)c.bg=FAULT_BG;
        switch(col){
            case 0->{c.tick=true;c.ticked=on;c.fault=fault;c.tickEnabled=on||e.loadable();}
            case 1->{
                String area=e.area();
                boolean shown=!"Other".equals(area)||!e.declaredArea.isBlank();
                c.a=shown?area+": ":"";c.ca=na?DIM:fault?FAULT:MUTED;c.fa=ui(14);
                c.b=shown?e.shortName():e.name;c.cb=na?DIM:on?TEXT:MUTED;c.fb=ui(14);
            }
            case 2->{
                String note=note(e);
                c.a=note==null?"":note+(e.description.isBlank()?"":"  ·  ");c.ca=fault?FAULT:DIM;c.fa=ui(13);
                c.b=e.description;c.cb=na?DIM:MUTED;c.fb=ui(13);
            }
            case 3->{
                c.a=e.version;c.ca=na?DIM:MUTED;c.fa=ui(13);
                Sources.Row u=updateRow(e);
                if(u!=null){c.b="  → "+u.offering().entry().version;c.cb=ACCENT;c.fb=ui(13);}
            }
            case 4->{c.a=e.author;c.ca=na?DIM:MUTED;c.fa=ui(13);}
            case 5->{
                if(updateRow(e)!=null){c.button="Update";c.buttonEnabled=!busy&&loaded;}
                else if(fromLink(e)){c.a="From a link";c.ca=DIM;c.fa=ui(12);}
            }
            default->{}
        }
    }
    /** The Available row updating this installed mod from its source, or null. */
    private Sources.Row updateRow(PackageInventory.Entry e){
        if(e.id==null)return null;
        for(Sources.Row r:getRows)if(r.kind()==Sources.Kind.UPDATE&&e.id.equals(r.offering().id()))return r;
        return null;
    }
    /** Installed from a link: it has no updates. */
    private boolean fromLink(PackageInventory.Entry e){
        Sources.Origin o=e.id==null?null:sources.origin(e.id);
        return o!=null&&o.repo().startsWith(Sources.LINK);
    }
    /** A disabled mod, listed when Show is Disabled: dimmed, its tick box greyed, never red. */
    private void styleDisabledMod(Cell c,PackageInventory.Entry e,int col){
        switch(col){
            case 0->{c.tick=true;c.ticked=false;c.tickEnabled=false;}
            case 1->{
                String area=e.area();
                boolean shown=!"Other".equals(area)||!e.declaredArea.isBlank();
                c.a=shown?area+": ":"";c.ca=DIM;c.b=shown?e.shortName():e.name;c.cb=DIM;
            }
            case 2->{c.a=e.description;c.ca=DIM;c.fa=ui(13);}
            case 3->{c.a=e.version;c.ca=DIM;c.fa=ui(13);}
            case 4->{c.a=e.author;c.ca=DIM;c.fa=ui(13);}
            default->{}
        }
    }
    private boolean flagged(PackageInventory.Entry e){return st.flagged(e);}
    private String note(PackageInventory.Entry e){return st.note(e);}
    private String names(Collection<String> ids){return st.names(ids);}

    private void fillMods(){
        String q=search.getText().strip().toLowerCase(Locale.ROOT),which=String.valueOf(show.getSelectedItem());
        List<PackageInventory.Entry> rows=new ArrayList<>();
        // Disabled lists only the disabled mods; the other choices leave them out.
        boolean disabledView="Disabled".equals(which);
        for(PackageInventory.Entry e:st.snapshot.entries()){
            if(isDisabled(e)!=disabledView)continue;
            if("Ticked".equals(which)&&!ticked(e))continue;
            if("Unticked".equals(which)&&ticked(e))continue;
            if("Favourites".equals(which)&&!isFavourite(e))continue;
            String hay=(e.name+" "+e.area()+" "+e.id+" "+e.version+" "+e.author+" "+e.description+" "+String.join(" ",e.tags)).toLowerCase(Locale.ROOT);
            if(!q.isEmpty()&&!hay.contains(q))continue;
            rows.add(e);
        }
        rows.sort(Comparator.comparing(PatchbayWindow::areaKey).thenComparing(e->e.shortName(),TextOrder::compareHumanText).thenComparing(e->e.directory.toString()));
        String keep=selectedMod;
        Point at=modsTable.getParent() instanceof JViewport v?v.getViewPosition():null;
        modsModel.set(rows);
        reselect(modsTable,keep==null?-1:indexOf(rows,e->e.key().equals(keep)));
        if(at!=null)((JViewport)modsTable.getParent()).setViewPosition(at);
        long tickedCount=modEntries().stream().filter(this::ticked).count();
        long off=st.snapshot.entries().size()-modEntries().size();
        long updates=updatesAvailable();
        modsCards.show(modsContent,st.snapshot.entries().isEmpty()&&loaded?"empty":"list");
        modsMeta.setText(st.snapshot.entries().size()+" installed · "+tickedCount+" ticked"+(off>0?" · "+off+" disabled":"")
            +(updates>0?" · "+updates+(updates==1?" update":" updates"):""));
        modsUpdateAll.setText(updates>1?"Update All ("+updates+")":"Update All");
        modsUpdateAll.setVisible(updates>0);modsUpdateAll.setEnabled(!busy&&loaded);
    }
    private static <T> int indexOf(List<T> rows,java.util.function.Predicate<T> p){for(int i=0;i<rows.size();i++)if(p.test(rows.get(i)))return i;return -1;}
    private static void reselect(JTable t,int row){
        if(row>=0){t.setRowSelectionInterval(row,row);t.scrollRectToVisible(t.getCellRect(row,0,true));}
        else t.clearSelection();
    }

    private void changeTick(PackageInventory.Entry e,boolean on){
        if(busy)return;
        ModsState.Tick t=st.tick(e,on);
        if(t.refused()!=null){setStatus(t.refused());return;}
        if(t.enabledAgain())saveDisabled();
        List<String> also=t.also();
        saveTicks();recompute();
        if(!also.isEmpty())setStatus("Also ticked "+String.join(", ",also)+": "+e.name+" needs "+(also.size()==1?"it":"them")+".");
        else if(!on){
            List<String> needing=st.needing(e);
            if(!needing.isEmpty())setStatus(String.join(", ",needing)+(needing.size()==1?" needs ":" need ")+e.name+": Load is blocked until you tick it again or untick "+(needing.size()==1?"that mod.":"them."));
        }
    }
    /**
     * The header tick box: 2 when every mod that can load is ticked, 1 when some mod is ticked, 0 when none is.
     * It covers every installed mod that isn't disabled, whatever the search or Show filter, as Load does.
     */
    private int allTicksState(){
        List<PackageInventory.Entry> all=modEntries();
        long loadable=all.stream().filter(PackageInventory.Entry::loadable).count();
        long on=all.stream().filter(PackageInventory.Entry::loadable).filter(this::ticked).count();
        if(loadable>0&&on==loadable)return 2;
        return all.stream().anyMatch(this::ticked)?1:0;
    }
    private void toggleAll(){
        long loadable=modEntries().stream().filter(PackageInventory.Entry::loadable).count();
        long on=modEntries().stream().filter(PackageInventory.Entry::loadable).filter(this::ticked).count();
        boolean next=on!=loadable;
        List<PackageInventory.Entry> active=modEntries();
        for(PackageInventory.Entry e:active)if(e.loadable()||!next&&ticked(e))st.requested.put(e.id,next);
        List<String> also=new ArrayList<>();
        boolean enabledAgain=false;
        if(next)for(PackageInventory.Entry e:active)if(ticked(e))enabledAgain|=st.tickPrerequisites(e,also);
        if(enabledAgain)saveDisabled();
        saveTicks();recompute();
        setStatus(next?"Every mod that can load is ticked."+(also.isEmpty()?"":" Also ticked "+String.join(", ",also)+": ticked mods need "+(also.size()==1?"it.":"them.")):"Every mod is unticked.");
    }

    // ---- Disable Mod / Enable Mod -----------------------------------------------------------
    private String whyNotDisable(PackageInventory.Entry e){return st.whyNotDisable(e);}
    private void disableMod(PackageInventory.Entry e){
        if(busy||isDisabled(e))return;
        String refused=st.disable(e);
        if(refused!=null){setStatus(refused);return;}
        saveTicks();saveDisabled();recompute();
        setStatus("Disabled "+e.name+": it isn't loaded and its errors are hidden. Choose Disabled in Show to find it again.");
    }
    private void enableMod(PackageInventory.Entry e){
        if(busy||!isDisabled(e))return;
        ModsState.Tick t=st.enable(e);
        saveTicks();saveDisabled();recompute();
        if(t.refused()!=null)setStatus("Enabled "+e.name+". "+t.refused());
        else setStatus("Enabled and ticked "+e.name+"."+(t.also().isEmpty()?"":" Also ticked "+String.join(", ",t.also())+": it needs "+(t.also().size()==1?"it.":"them.")));
    }
    private void saveDisabled(){
        try{st.saveDisabled();}catch(IOException ex){setStatus("The disabled mods couldn't be saved: "+ex.getMessage());}
    }

    /**
     * A Library list's right-click menu (also Shift+F10 or the menu key): the selected row's own actions, as its bar
     * offers them (Install or Update first, then the rest, Remove… last).
     */
    private void installBarMenu(ListTable t){
        t.addMouseListener(new MouseAdapter(){
            @Override public void mousePressed(MouseEvent e){maybeMenu(e);}
            @Override public void mouseReleased(MouseEvent e){maybeMenu(e);}
            private void maybeMenu(MouseEvent e){
                if(!e.isPopupTrigger())return;
                int row=t.rowAtPoint(e.getPoint());
                if(row<0)return;
                t.setRowSelectionInterval(row,row);t.requestFocusInWindow();
                showBarMenu(t,e.getX(),e.getY());
            }
        });
        InputMap in=t.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT);
        in.put(KeyStroke.getKeyStroke(KeyEvent.VK_F10,InputEvent.SHIFT_DOWN_MASK),"row-menu");
        in.put(KeyStroke.getKeyStroke(KeyEvent.VK_CONTEXT_MENU,0),"row-menu");
        t.getActionMap().put("row-menu",new AbstractAction(){@Override public void actionPerformed(ActionEvent x){
            int row=t.getSelectedRow();
            if(row<0)return;
            Rectangle r=t.getCellRect(row,0,true);
            showBarMenu(t,r.x+8,r.y+r.height);
        }});
    }
    private void showBarMenu(ListTable t,int x,int y){
        JComponent[] bar=barContent();
        if(bar==null||bar.length<2)return;
        List<FlatButton> buttons=new ArrayList<>();
        collectButtons(bar[1],buttons);
        List<FlatButton> first=new ArrayList<>(),rest=new ArrayList<>(),last=new ArrayList<>();
        for(FlatButton b:buttons){
            String n=b.getText();
            if(n.endsWith("…")&&n.startsWith("Remove"))last.add(b);
            else if(n.equals("Install")||n.equals("Update")||n.equals("Replace"))first.add(b);
            else rest.add(b);
        }
        JPopupMenu menu=popupMenu();
        for(List<FlatButton> group:List.of(first,rest,last)){
            if(group==last&&!last.isEmpty()&&menu.getComponentCount()>0)menu.add(menuRule());
            for(FlatButton b:group)menu.add(menuItem(b.getText(),b.isEnabled()?null:b.getToolTipText(),b.isEnabled(),b::doClick));
        }
        if(menu.getComponentCount()>0)menu.show(t,x,y);
    }
    private static void collectButtons(Component c,List<FlatButton> out){
        if(c instanceof FlatButton b){if(b.isVisible())out.add(b);return;}
        if(c instanceof Container k)for(Component x:k.getComponents())collectButtons(x,out);
    }
    /** The Mods list's right-click menu (also Shift+F10 or the menu key): the selected mod's own actions. */
    private void installModMenu(){
        modsTable.addMouseListener(new MouseAdapter(){
            @Override public void mousePressed(MouseEvent e){maybeMenu(e);}
            @Override public void mouseReleased(MouseEvent e){maybeMenu(e);}
            private void maybeMenu(MouseEvent e){
                if(!e.isPopupTrigger())return;
                int row=modsTable.rowAtPoint(e.getPoint());
                if(row<0)return;
                modsTable.setRowSelectionInterval(row,row);modsTable.requestFocusInWindow();
                showModMenu(modsModel.get(row),e.getX(),e.getY());
            }
        });
        InputMap in=modsTable.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT);
        in.put(KeyStroke.getKeyStroke(KeyEvent.VK_F10,InputEvent.SHIFT_DOWN_MASK),"mod-menu");
        in.put(KeyStroke.getKeyStroke(KeyEvent.VK_CONTEXT_MENU,0),"mod-menu");
        modsTable.getActionMap().put("mod-menu",new AbstractAction(){@Override public void actionPerformed(ActionEvent x){
            int row=modsTable.getSelectedRow();
            if(row<0||row>=modsModel.rows.size())return;
            Rectangle r=modsTable.getCellRect(row,1,true);
            showModMenu(modsModel.get(row),r.x+8,r.y+r.height);
        }});
    }
    private void showModMenu(PackageInventory.Entry e,int x,int y){modMenu(e).show(modsTable,x,y);}
    /** A mod's right-click menu (also Shift+F10 and the menu key). */
    private JPopupMenu modMenu(PackageInventory.Entry e){
        JPopupMenu menu=popupMenu();
        if(e.documentation!=null)menu.add(menuItem("README",null,true,()->openReadme(e)));
        if(e.homepage!=null)menu.add(menuItem("Open on the Web",null,true,()->openLink(e.homepage.toString())));
        menu.add(menuItem("Open Folder",null,true,()->openFolder(e.directory)));
        if(e.id!=null)menu.add(menuItem(isFavourite(e)?"Remove from Favourites":"Add to Favourites",null,true,()->toggleFavourite(e)));
        menu.add(menuRule());
        if(isDisabled(e))menu.add(menuItem("Enable Mod",null,!busy,()->enableMod(e)));
        else{String why=whyNotDisable(e);menu.add(menuItem("Disable Mod",why==null?null:"Can't: "+why,why==null&&!busy,()->disableMod(e)));}
        if(e.id!=null&&sources.origin(e.id)==null){
            boolean offered=!Sources.offering(catalog,e.id).isEmpty();
            menu.add(menuItem("Track Updates From…",offered?null:"Can't: none of your sources has it",offered&&!busy,()->trackUpdates(e)));
        }
        String whyNot=whyNotRemove(e);
        menu.add(menuItem("Remove Mod…",whyNot==null?null:"Can't: "+whyNot,whyNot==null&&!busy,()->removeMod(e)));
        return menu;
    }
    private static final String DEVICE_FOLDERS="Device folders…";
    /** Whether this is the mod whose device folders Settings' Device folders edits (Framework: Nitro Devices). */
    private boolean hasDeviceFolders(PackageInventory.Entry e){
        FolderListConfig devices=DeviceFoldersTool.config(service.paths().mods);
        return devices!=null&&e.id!=null&&e.id.equals(devices.modId);
    }
    private void saveTicks(){
        try{service.saveEnabled(st.requested);}catch(IOException ex){setStatus("Ticks couldn't be saved: "+ex.getMessage());}
    }

    // ---- Install from File (mods) ------------------------------------------------------------------
    /** Install from File… (the button, Ctrl/Cmd+O): mod ZIPs chosen in the system's file dialog, several at once. */
    private void chooseMods(){
        if(busy||!loaded)return;
        List<Path> zips=NativeFilePicker.openMany(frame,"add-mod","Install mods (ZIP files)","zip");
        if(!zips.isEmpty())addMods(zips);
    }
    /** ZIPs dropped anywhere on the window are added as with Install from File…; the Mods list keeps Copy. */
    private void installModDrop(){
        TransferHandler copy=modsTable.getTransferHandler();
        final class Drop extends TransferHandler {
            @Override public boolean canImport(TransferSupport s){
                return !busy&&loaded&&s.isDataFlavorSupported(java.awt.datatransfer.DataFlavor.javaFileListFlavor);
            }
            @Override public boolean importData(TransferSupport s){
                if(!canImport(s))return false;
                try{
                    @SuppressWarnings("unchecked")
                    List<java.io.File> files=(List<java.io.File>)s.getTransferable().getTransferData(java.awt.datatransfer.DataFlavor.javaFileListFlavor);
                    List<Path> paths=files.stream().map(java.io.File::toPath).toList();
                    if(paths.isEmpty())return false;
                    SwingUtilities.invokeLater(()->addMods(paths));
                    return true;
                }catch(Exception ex){setStatus("The dropped files couldn't be read: "+ex.getMessage());return false;}
            }
            @Override public int getSourceActions(JComponent c){return copy==null?NONE:copy.getSourceActions(c);}
            @Override public void exportToClipboard(JComponent c,java.awt.datatransfer.Clipboard clip,int action){if(copy!=null)copy.exportToClipboard(c,clip,action);}
        }
        Drop drop=new Drop();
        frame.setTransferHandler(drop);
        modsTable.setTransferHandler(drop);
        if(modsTable.getParent() instanceof JViewport v)v.setTransferHandler(drop);
    }
    private record AddChecks(List<ModInstaller.Checked> ok,List<String> refused){}
    private record AddResult(List<String> added,List<String> replaced,List<String> failed){}
    /** Checks every ZIP before anything is written, asks once before replacing installed mods,
     *  installs, then reads everything again as on startup, which ticks a new mod that can load. */
    private void addMods(List<Path> zips){
        if(busy||!loaded)return;
        closeReader();activate(Page.MODS);
        Path mods=service.paths().mods;
        runAsync("Checking "+(zips.size()==1?zips.get(0).getFileName().toString():zips.size()+" ZIP files"),false,()->{
            Files.createDirectories(mods);
            ModInstaller.removeLeftovers(mods);
            List<ModInstaller.Checked> ok=new ArrayList<>();List<String> refused=new ArrayList<>();
            Set<String> ids=new HashSet<>();
            for(Path zip:zips){
                String file=zip.getFileName().toString();
                if(!file.toLowerCase(Locale.ROOT).endsWith(".zip")){refused.add(file+" isn't a ZIP");continue;}
                try{
                    ModInstaller.Checked c=ModInstaller.check(zip,mods);
                    if(ids.add(c.id()))ok.add(c);else refused.add(file+" has the same mod as another ZIP");
                }catch(IOException ex){refused.add(file+" can't be added: "+ex.getMessage());}
            }
            return new AddChecks(ok,refused);
        },checks->installChecked(checks.ok(),checks.refused()));
    }
    /** The Replace question's note for a framework Patchbay ships (by hand: Install from File… or from Link): forks of a shared framework are a risk to every mod on it. */
    private static String frameworkReplaceNote(String name){
        return name+" comes with Patchbay, and other mods depend on it. Only replace it with a build from Patchbay's own releases.";
    }
    private void installChecked(List<ModInstaller.Checked> ok,List<String> refused){
        List<ModInstaller.Checked> replacing=ok.stream().filter(ModInstaller.Checked::replaces).toList();
        List<ModInstaller.Checked> go=new ArrayList<>(ok);
        List<String> kept=new ArrayList<>();
        if(!replacing.isEmpty()){
            List<String> lines=new ArrayList<>();
            for(ModInstaller.Checked c:replacing)lines.add(c.name()+" "+c.installedVersion()+" → "+c.version());
            boolean one=replacing.size()==1;
            List<String> frameworks=replacing.stream().filter(c->Sources.SHIPPED.contains(c.id())).map(ModInstaller.Checked::name).toList();
            String note=frameworks.isEmpty()?(one?"Its":"Their")+" ticks and settings stay."
                :one?frameworkReplaceNote(frameworks.get(0))
                :String.join(", ",frameworks)+(frameworks.size()==1?" comes":" come")+" with Patchbay, and other mods depend on "
                    +(frameworks.size()==1?"it. Only replace it with a build":"them. Only replace them with builds")+" from Patchbay's own releases. Their ticks and settings stay.";
            if(!PromptDialog.confirm(frame,one?"Replace "+replacing.get(0).name()+"?":"Replace "+replacing.size()+" installed mods?",
                String.join("\n",lines),note,"Replace")){
                go.removeAll(replacing);
                for(ModInstaller.Checked c:replacing)kept.add(c.name());
            }
        }
        if(go.isEmpty()){
            List<String> parts=new ArrayList<>(refused);
            if(!kept.isEmpty())parts.add("Kept "+String.join(", ",kept)+" as installed");
            setStatus(parts.isEmpty()?"Nothing added.":String.join(". ",parts)+".");
            return;
        }
        Path mods=service.paths().mods;
        runAsync("Adding "+(go.size()==1?go.get(0).name():go.size()+" mods"),false,()->{
            List<String> added=new ArrayList<>(),replaced=new ArrayList<>(),failed=new ArrayList<>();
            for(ModInstaller.Checked c:go){
                try{
                    ModInstaller.install(c,mods);
                    if(c.replaces())replaced.add(c.name()+" ("+c.installedVersion()+" → "+c.version()+")");else added.add(c.name());
                }catch(IOException ex){failed.add(c.zip().getFileName()+" can't be added: "+ex.getMessage());}
            }
            return new AddResult(added,replaced,failed);
        },r->{
            List<String> parts=new ArrayList<>();
            if(!r.added().isEmpty())parts.add("Added "+String.join(", ",r.added()));
            if(!r.replaced().isEmpty())parts.add("Replaced "+String.join(", ",r.replaced()));
            if(!kept.isEmpty())parts.add("Kept "+String.join(", ",kept)+" as installed");
            parts.addAll(refused);parts.addAll(r.failed());
            String summary=String.join(". ",parts)+".";
            setStatus(summary);
            readEverything(false,()->setStatus(summary));
        });
    }

    // =====================================================================================
    // Get Mods: mods from GitHub sources ({@link Sources})
    // =====================================================================================
    private static final String SOURCE_WARNING="Mods and devices from this source run inside Bitwig with full access to your computer and your projects. "
        +AppText.NAME+" checks that each is a valid mod or device file, but not what it does, so only add sources from people you trust."
        +"\n\nThemes, fonts and icons are checked to hold only colours, fonts and images.";
    private static final DateTimeFormatter CHECK_TIME=DateTimeFormatter.ofPattern("d MMM, HH:mm").withZone(ZoneId.systemDefault());

    private JComponent buildGetModsPage(){
        getTable.setDefaultRenderer(Object.class,new Cell((c,row,col)->styleGet(c,getModel.get(row),col)));
        getTable.columns("getmods",ListTable.FILL,ListTable.FIT,ListTable.FIT,ListTable.FIT,ListTable.FIT);
        installBarMenu(getTable);
        getTable.getSelectionModel().addListSelectionListener(e->{
            if(e.getValueIsAdjusting())return;
            int row=getTable.getSelectedRow();
            selectedGet=row<0?null:rowKey(getModel.get(row));
            updateSelectionBar();
        });
        getTable.getAccessibleContext().setAccessibleDescription("Mods from your sources. Enter shows a mod's options; Escape hides them.");
        getSearch.getDocument().addDocumentListener(new DocumentListener(){
            public void insertUpdate(DocumentEvent e){fillGet();}public void removeUpdate(DocumentEvent e){fillGet();}public void changedUpdate(DocumentEvent e){fillGet();}
        });
        getSearch.setMaximumSize(new Dimension(250,CONTROL_HEIGHT));
        Dimension showSize=new Dimension(getShow.getPreferredSize().width+18,CONTROL_HEIGHT);
        getShow.setPreferredSize(showSize);getShow.setMaximumSize(showSize);
        getShow.addActionListener(e->fillGet());
        getSource.addActionListener(e->{if(!fillingSourceFilter)fillGet();});
        sizeSourceFilter();
        checkAll.addActionListener(e->refreshSources(true,false));
        getSources.addActionListener(e->showSources());

        addSource.addActionListener(e->addSource());
        sourcesCheckAll.addActionListener(e->refreshSources(true,false));

        // Checking: a centred message (no list yet) or a strip above the list; nothing is blocked.
        JPanel middle=new JPanel(new PageCentre());middle.setBackground(WELL);
        JPanel stack=new JPanel();stack.setOpaque(false);stack.setLayout(new BoxLayout(stack,BoxLayout.Y_AXIS));
        Dimension bar=new Dimension(320,4);checkingBar.setPreferredSize(bar);checkingBar.setMaximumSize(bar);
        for(JComponent c:List.of(checkingTitle,checkingLine,checkingDetail,checkingBar))c.setAlignmentX(0.5f);
        stack.add(checkingTitle);stack.add(Box.createVerticalStrut(8));stack.add(checkingLine);stack.add(Box.createVerticalStrut(4));
        stack.add(checkingDetail);stack.add(Box.createVerticalStrut(14));stack.add(checkingBar);
        middle.add(stack);
        getContent.setBackground(WELL);
        getContent.add(scroll(getTable,WELL),"list");
        getContent.add(middle,"checking");
        getContent.add(empty(PageIcons.MODS,"No mods from your sources","Check All looks again; Sources… adds another source."),"empty");
        progressStrip.setBackground(FRAME);
        progressStrip.setBorder(new CompoundBorder(new MatteBorder(0,0,1,0,SHADOW),new EmptyBorder(9,14,9,14)));
        JPanel stripText=new JPanel();stripText.setOpaque(false);stripText.setLayout(new BoxLayout(stripText,BoxLayout.X_AXIS));
        stripText.add(stripLine);stripText.add(Box.createHorizontalStrut(12));stripText.add(stripDetail);
        Dimension strip=new Dimension(240,4);stripBar.setPreferredSize(strip);stripBar.setMaximumSize(strip);
        JPanel barBox=new JPanel(new GridBagLayout());barBox.setOpaque(false);barBox.add(stripBar);
        progressStrip.add(stripText,BorderLayout.CENTER);progressStrip.add(barBox,BorderLayout.EAST);
        progressStrip.setVisible(false);
        JPanel listArea=new JPanel(new BorderLayout());listArea.setBackground(WELL);
        listArea.add(progressStrip,BorderLayout.NORTH);listArea.add(getContent,BorderLayout.CENTER);
        JPanel content=new JPanel(new BorderLayout());content.setBackground(WELL);
        content.add(listArea,BorderLayout.CENTER);
        return libraryPage(Page.GET_MODS,getMeta,List.of(getSearch,label("Show",ui(13),MUTED),getShow,getSource),List.of(checkAll,getSources),content);
    }

    private static String rowKey(Sources.Row r){return r.offering().repo()+"#"+r.offering().asset();}
    private Sources.Row selectedGetRow(){int r=getTable.getSelectedRow();return r<0||r>=getModel.items.size()?null:getModel.get(r);}
    private long updatesAvailable(){return getRows.stream().filter(r->r.kind()==Sources.Kind.UPDATE).count();}

    private void styleGet(Cell c,Sources.Row r,int col){
        PackageInventory.Entry e=r.offering().entry();
        boolean quiet=r.kind()==Sources.Kind.UNAVAILABLE||r.kind()==Sources.Kind.NEEDS;
        switch(col){
            case 0->{
                String area=e.area();
                boolean shown=!"Other".equals(area)||!e.declaredArea.isBlank();
                c.a=shown?area+": ":"";c.ca=quiet?DIM:MUTED;c.b=shown?e.shortName():e.name;c.cb=quiet?DIM:TEXT;
            }
            case 1->{c.a=e.author;c.ca=quiet?DIM:MUTED;c.fa=ui(13);}
            case 2->{c.a=r.offering().repo();c.ca=quiet?DIM:MUTED;c.fa=ui(13);}
            case 3->{c.a=e.version;c.ca=quiet?DIM:MUTED;c.fa=ui(13);if(r.offering().prerelease()){c.b="  pre-release";c.cb=DIM;c.fb=ui(12);}}
            case 4->{
                // A status, not a button: regular weight like the other columns; only an update stands out.
                c.a=r.status();c.fa=ui(13);
                c.ca=switch(r.kind()){case UPDATE->ACCENT;case INSTALL,INSTALLED->TEXT;case BROKEN->FAULT;case HAND,ELSEWHERE->MUTED;default->DIM;};
            }
            default->{}
        }
    }
    /** A source's Settings line: what it gives, when it was checked (or why it can't be read), and the line's
     *  colour: null for grey, "fault" for an error, "busy" while it is checked. */
    private String[] sourceText(Sources.Source s){
        Sources.Status at=catalog.status().get(s.repo());
        if(!s.on())return new String[]{"Off","",null};
        int devs=deviceCatalog.counts().getOrDefault(s.repo(),0);
        List<String> gives=new ArrayList<>();
        if(at!=null&&at.mods()>0)gives.add(at.mods()+(at.mods()==1?" mod":" mods"));
        if(devs>0)gives.add(devs+(devs==1?" device":" devices"));
        for(ThemePages t:themePages.values()){
            long n=themeCatalog.offerings().stream().filter(o->o.repo().equalsIgnoreCase(s.repo())&&o.item().main()==t.part).count();
            if(n>0)gives.add(n+" "+(n==1?t.one:t.many));
        }
        String what=at==null||at.checked()==null?"":at.release().isEmpty()?"No release yet":gives.isEmpty()?"Nothing usable":String.join(", ",gives);
        if(checking.contains(s.repo())||pendingCheck.contains(s.repo()))return new String[]{what,checking.contains(s.repo())?"Checking…":"Waiting to check…","busy"};
        if(at!=null&&at.error()!=null)return new String[]{what,at.error(),"fault"};
        return new String[]{what,at==null||at.checked()==null?"Not checked yet":"Checked "+CHECK_TIME.format(at.checked()),null};
    }

    private void fillGet(){
        String q=getSearch.getText().strip().toLowerCase(Locale.ROOT),which=String.valueOf(getShow.getSelectedItem());
        String from=String.valueOf(getSource.getSelectedItem());
        List<Sources.Row> rows=new ArrayList<>();
        for(Sources.Row r:getRows){
            Sources.Kind k=r.kind();
            if(!ALL_SOURCES.equals(from)&&!r.offering().repo().equalsIgnoreCase(from))continue;
            boolean isInstalled=k==Sources.Kind.INSTALLED||k==Sources.Kind.UPDATE||k==Sources.Kind.HAND||k==Sources.Kind.ELSEWHERE||k==Sources.Kind.SHIPPED;
            if("Not installed".equals(which)&&isInstalled)continue;
            if("Installed".equals(which)&&!isInstalled)continue;
            if("Updates".equals(which)&&k!=Sources.Kind.UPDATE)continue;
            PackageInventory.Entry e=r.offering().entry();
            String hay=(e.name+" "+e.area()+" "+e.id+" "+e.version+" "+e.author+" "+e.description+" "+r.offering().repo()+" "+String.join(" ",e.tags)).toLowerCase(Locale.ROOT);
            if(!q.isEmpty()&&!hay.contains(q))continue;
            rows.add(r);
        }
        rows.sort(Comparator.comparing((Sources.Row r)->r.offering().entry().area().toLowerCase(Locale.ROOT))
            .thenComparing(r->r.offering().entry().shortName(),TextOrder::compareHumanText).thenComparing(r->r.offering().repo().toLowerCase(Locale.ROOT)));
        String keep=selectedGet;
        getModel.set(rows);
        reselect(getTable,keep==null?-1:indexOf(rows,r->rowKey(r).equals(keep)));
        long updates=updatesAvailable();
        int on=(int)sources.sources().stream().filter(Sources.Source::on).count();
        Instant last=catalog.status().values().stream().map(Sources.Status::checked).filter(Objects::nonNull).min(Comparator.naturalOrder()).orElse(null);
        String state=sourcesRefreshing?"checking…":last==null?"not checked yet":"checked "+CHECK_TIME.format(last);
        getMeta.setText(getRows.size()+(getRows.size()==1?" mod":" mods")+" from "+on+(on==1?" source":" sources")
            +(updates>0?" · "+updates+(updates==1?" update":" updates"):"")+" · "+state);
        updateProgressView();
        updateControls();
    }
    private void fillSources(){
        List<Sources.Source> list=sources.sources();
        if(page==Page.SETTINGS)fillSourceRows();
        fillSourceFilter(list);
    }
    /** The source filter lists the sources that are on; a choice that is gone goes back to All sources. */
    private void fillSourceFilter(List<Sources.Source> list){
        List<String> items=new ArrayList<>();items.add(ALL_SOURCES);
        for(Sources.Source s:list)if(s.on())items.add(s.repo());
        String chosen=String.valueOf(getSource.getSelectedItem());
        List<String> now=new ArrayList<>();
        for(int i=0;i<getSource.getItemCount();i++)now.add(getSource.getItemAt(i));
        if(now.equals(items))return;
        fillingSourceFilter=true;
        try{
            getSource.removeAllItems();
            for(String i:items)getSource.addItem(i);
            String keep=items.stream().filter(i->i.equalsIgnoreCase(chosen)).findFirst().orElse(ALL_SOURCES);
            getSource.setSelectedItem(keep);
        }finally{fillingSourceFilter=false;}
        sizeSourceFilter();
        if(!keep(chosen,items))fillGet();
    }
    private static boolean keep(String chosen,List<String> items){return items.stream().anyMatch(i->i.equalsIgnoreCase(chosen));}
    private void sizeSourceFilter(){
        getSource.setPreferredSize(null);
        Dimension d=new Dimension(Math.min(280,Math.max(150,getSource.getPreferredSize().width+18)),CONTROL_HEIGHT);
        getSource.setPreferredSize(d);getSource.setMaximumSize(d);getSource.revalidate();
    }

    private long lastOnlineRefresh;
    /** The sources being checked on GitHub now (their rows say Checking…), and checks asked for meanwhile. */
    private final Set<String> checking=new TreeSet<>(String.CASE_INSENSITIVE_ORDER),pendingCheck=new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
    private boolean pendingRead,pendingLoud;
    /** Reads the sources: every source that is on from GitHub when {@code online}, else from the cache only.
     *  {@code quiet}: the status line isn't touched (the check when Patchbay opens, opening Get Mods). */
    private void refreshSources(boolean online,boolean quiet){
        Set<String> repos=new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        if(online)for(Sources.Source s:sources.sources())if(s.on())repos.add(s.repo());
        checkSources(repos,quiet);
        if(online)checkReleases(true);
    }
    /** Reads Patchbay's releases (the update line, the maps release) off the event thread. */
    private void checkReleases(boolean quiet){
        if(releasesChecking)return;
        releasesChecking=true;getMap.setEnabled(false);getMap.setText("Checking…");
        new SwingWorker<PatchbayReleases.Info,Void>(){
            @Override protected PatchbayReleases.Info doInBackground() throws Exception {return releases.check();}
            @Override protected void done(){
                releasesChecking=false;getMap.setEnabled(true);getMap.setText("Check Now");
                try{releaseInfo=get();if(!quiet)setStatus(mapsChecked());}
                catch(Exception ex){if(!quiet)setStatus("GitHub couldn't be read for maps: "+cause(ex).getMessage());}
                showUpdate();
                if(loaded)fillMaps();
            }
        }.execute();
    }
    private String mapsChecked(){
        MapPacks.Pack inUse=st.maps.inUse();
        if(inUse!=null)return newerMap(inUse)!=null?"Checked the maps release: a newer map for Bitwig "+inUse.bitwig()+" is there.":"Checked the maps release: your map is up to date.";
        if(missingMap()!=null)return "Checked the maps release: the map for Bitwig "+st.maps.installedVersion()+" is there.";
        return "Checked the maps release.";
    }
    private void showUpdate(){
        String ready=readyUpdate(),newer=PatchbayReleases.update(releaseInfo,JavaPreparer.LOADER_VERSION);
        if(ready!=null){
            boolean helper=updater.helperWaiting();
            updateLabel.setText(updateWait!=null||helper?"Update waiting":"Update ready");
            updateLabel.setToolTipText(helper?AppText.NAME+" "+ready+" installs once "+AppText.NAME+" and Bitwig have closed"
                :updateWait!=null?AppText.NAME+" "+ready+" installs when Bitwig closes; "+AppText.NAME+" then opens again"
                :AppText.NAME+" "+ready+" installs when you close "+AppText.NAME+". Click to install it now.");
        }else{
            updateLabel.setText(newer==null?"":"Update available");
            updateLabel.setToolTipText(newer==null?null:AppText.NAME+" "+newer+": download it; it installs when "+AppText.NAME+" restarts");
        }
        updateLabel.setVisible(ready!=null||newer!=null);
    }
    /** The update unpacked and waiting for a restart, when it is newer than this version. */
    private String readyUpdate(){
        String v=updater.readyVersion();
        return v!=null&&Sources.newer(v,JavaPreparer.LOADER_VERSION)?v:null;
    }

    // ---- updating Patchbay ----

    private void updateClicked(){
        if(updateBusy||updateWait!=null)return;
        if(updater.helperWaiting()){setStatus("The update installs once "+AppText.NAME+" and Bitwig have closed.");return;}
        String ready=readyUpdate();
        if(ready!=null){askRestart(ready);return;}
        String newer=PatchbayReleases.update(releaseInfo,JavaPreparer.LOADER_VERSION);
        if(newer==null)return;
        PatchbayReleases.AppAsset a=releaseInfo.app(UnsupportedBitwig.platform());
        if(a==null){ // no download for this platform: the release page says what to do
            if(releaseInfo.latestUrl()!=null)openLink(releaseInfo.latestUrl());
            return;
        }
        String notes=releaseInfo.latestUrl();
        if(!updateDialog(frame,newer,a.size(),notes==null?null:()->openLink(notes)).ask())return;
        downloadUpdate(a);
    }
    /** "Update Patchbay": the version, its size, a link to the release notes; Download or Cancel. */
    static PromptDialog updateDialog(Window owner,String version,long size,Runnable notes){
        PromptDialog d=new PromptDialog(owner,"Update "+AppText.NAME,
            AppText.NAME+" "+version+" is available. Download it ("+megabytes(size)+") and get it ready to install?",
            "Your mods, maps, sessions and settings stay as they are. You choose next whether to install it now or when you close "+AppText.NAME+".","Download","Cancel",false);
        if(notes!=null)d.link("Release notes",notes);
        return d;
    }
    /** "Patchbay X is ready": Install Now (Patchbay closes, updates and opens again) or Install Later (when it closes). */
    static PromptDialog installDialog(Window owner,String version,boolean bitwigRunning){
        return new PromptDialog(owner,AppText.NAME+" "+version+" is ready","Install it now or later?",
            bitwigRunning?"Bitwig is running: either way it is installed once Bitwig has closed."
                :"Install Now closes "+AppText.NAME+", updates it and opens it again. Install Later updates it when you close "+AppText.NAME+".",
            "Install Now","Install Later",false);
    }
    /** Said on its own after Install Later: when the update goes in. */
    static PromptDialog laterMessage(Window owner,String version,boolean bitwigRunning){
        return new PromptDialog(owner,AppText.NAME+" "+version,
            AppText.NAME+" will install the update "+(bitwigRunning?"once you close it and Bitwig has closed.":"when you close it."),null,"OK",null,false);
    }
    private void downloadUpdate(PatchbayReleases.AppAsset a){
        updateBusy=true;
        setStatus("Downloading "+AppText.NAME+" "+a.version()+"…");
        new SwingWorker<String,Long>(){
            @Override protected String doInBackground() throws Exception {
                Path zip=releases.download(a,updater.dir,n->publish(n));
                try{return updater.stage(zip);}finally{Files.deleteIfExists(zip);}
            }
            @Override protected void process(List<Long> got){
                long n=got.get(got.size()-1);
                if(a.size()>0)setStatus("Downloading "+AppText.NAME+" "+a.version()+"… "+Math.min(100,n*100/a.size())+"%");
            }
            @Override protected void done(){
                updateBusy=false;
                try{
                    String v=get();
                    showUpdate();
                    setStatus(AppText.NAME+" "+v+" is ready to install.");
                    askRestart(v);
                }catch(Exception ex){
                    Throwable c=cause(ex);
                    setStatus(c instanceof GitHub.Mismatch
                        ?"The update wasn't installed: the download doesn't match GitHub's checksum. "+AppText.NAME+" is as it was."
                        :"The update couldn't be downloaded: "+c.getMessage()+". "+AppText.NAME+" is as it was.");
                    showUpdate();
                }
            }
        }.execute();
    }
    private boolean bitwigBusy(){return sessionRunning||service.bitwigRunning();}
    private void askRestart(String version){
        if(!installDialog(frame,version,bitwigBusy()).ask()){
            setStatus(AppText.NAME+" "+version+" installs when you close "+AppText.NAME+".");
            showUpdate();
            // The choice closes first; the message then opens on its own (one dialog at a time).
            SwingUtilities.invokeLater(()->laterMessage(frame,version,bitwigBusy()).ask());
            return;
        }
        restartWhenFree(PatchbayUpdate.READY);
    }
    /** Restarts into update/{@code source}/ now, or once Bitwig has closed. */
    private void restartWhenFree(String source){
        if(!bitwigBusy()){restartInto(source);return;}
        setStatus("The update waits for Bitwig to close. "+AppText.NAME+" then restarts.");
        updateWait=new javax.swing.Timer(2000,e->{
            if(bitwigBusy())return;
            updateWait.stop();updateWait=null;
            restartInto(source);
        });
        updateWait.start();
        showUpdate();
    }
    private void restartInto(String source){
        try{updater.startSwap(source,ProcessHandle.current().pid(),true);}
        catch(IOException ex){setStatus("The update couldn't start: "+ex.getMessage()+". "+AppText.NAME+" is as it was.");showUpdate();return;}
        swapStarted=true;
        frame.dispose();
        System.exit(0);
    }
    /** A helper has been started for this process (Install Now, Restore): closing starts no other. */
    private boolean swapStarted;
    /**
     * The window is closing: a downloaded update is put in place once this process has exited (and Bitwig has
     * closed), without opening Patchbay again. Not while a download runs, nor when a helper already waits.
     */
    private void installOnClose(){
        if(swapStarted||updateBusy||readyUpdate()==null||updater.helperWaiting())return;
        try{updater.startSwap(PatchbayUpdate.READY,ProcessHandle.current().pid(),false);swapStarted=true;}
        catch(IOException ex){/* it stays ready: the next close tries again */}
    }
    private void restorePrevious(){
        String prev=updater.previousVersion();
        if(prev==null){fillSettings();return;}
        if(!PromptDialog.confirm(frame,"Restore "+AppText.NAME+" "+prev+"?",AppText.NAME+" restarts as version "+prev+", the version before the last update.",
            "Your mods, maps, sessions and settings stay as they are."+(bitwigBusy()?" Bitwig is running: "+AppText.NAME+" restarts once Bitwig has closed.":""),"Restore and Restart"))return;
        restartWhenFree(PatchbayUpdate.PREVIOUS);
    }
    /** What the last update did, said once when the window opens: the status line, or a message when it went wrong. */
    void updateOutcome(PatchbayUpdate.Outcome o){
        if(o==null)return;
        if(o.kind().equals("updated")||o.kind().equals("restored"))setStatus(o.message());
        else PromptDialog.inform(frame,AppText.NAME+" update",o.message());
    }
    /** Reads the sources off the event thread, {@code repos} from GitHub and the rest from the cache. A check asked
     *  for while one runs waits for it, then runs: nothing asked for is dropped. */
    /** The devices a refresh read, handed from its worker to the event thread. */
    private volatile Devices.Catalog nextDevices;
    private void checkSources(Set<String> repos,boolean quiet){
        if(sourcesRefreshing){pendingCheck.addAll(repos);pendingRead=true;pendingLoud|=!quiet;fillSources();return;}
        if(!repos.isEmpty())lastOnlineRefresh=System.currentTimeMillis();
        sourcesRefreshing=true;checking.clear();checking.addAll(repos);progress=null;
        fillSources();fillGet();
        List<Sources.Source> list=sources.sources();
        Set<String> live=Set.copyOf(checking);
        new SwingWorker<Sources.Catalog,Sources.Progress>(){
            @Override protected Sources.Catalog doInBackground(){
                Sources.Catalog c=sources.refresh(list,live,this::publish);
                // The same releases' device files (their headers read once; the rest from the cache).
                nextDevices=devices.refresh(list,live);
                // And their themes, font sets and icon sets (each ZIP's list of files read once).
                nextThemes=themes.refresh(list,live);
                return c;
            }
            @Override protected void process(List<Sources.Progress> chunks){progress=chunks.get(chunks.size()-1);updateProgressView();}
            @Override protected void done(){
                sourcesRefreshing=false;checking.clear();progress=null;
                try{catalog=get();}catch(Exception ex){if(!quiet)setStatus("The sources couldn't be read: "+cause(ex).getMessage());}
                if(nextDevices!=null){deviceCatalog=nextDevices;nextDevices=null;}
                if(nextThemes!=null){themeCatalog=nextThemes;nextThemes=null;}
                readDevices(null);readThemes(null);
                fillSources();
                recomputeGet(()->{
                    if(!quiet){
                        List<Sources.Status> read=new ArrayList<>();
                        for(String r:live)if(catalog.status().get(r)!=null)read.add(catalog.status().get(r));
                        long failed=read.stream().filter(s->s.error()!=null).count();
                        long updates=updatesAvailable();
                        if(live.size()==1){
                            String r=live.iterator().next();Sources.Status s=catalog.status().get(r);
                            setStatus(s==null?"Checked "+r+".":s.error()!=null?r+" couldn't be read: "+s.error()
                                :"Checked "+r+": "+s.mods()+(s.mods()==1?" mod":" mods")+(s.release().isEmpty()?", no release yet.":s.releases()==1?" in release "+s.release()+".":" in "+s.releases()+" releases."));
                        }else setStatus(failed>0?failed+(failed==1?" source":" sources")+" couldn't be read; see Settings › Sources."
                            :"Sources checked"+(updates>0?": "+updates+(updates==1?" update":" updates")+" available.":"."));
                    }
                    if(pendingRead){
                        Set<String> next=new TreeSet<>(String.CASE_INSENSITIVE_ORDER);next.addAll(pendingCheck);
                        boolean nextQuiet=!pendingLoud;
                        pendingCheck.clear();pendingRead=false;pendingLoud=false;
                        checkSources(next,nextQuiet);
                    }
                });
            }
        }.execute();
    }
    /** Shows where a check on GitHub has got: centred while the list is empty, else in the strip above it. */
    private void updateProgressView(){
        boolean active=sourcesRefreshing&&!checking.isEmpty();
        if(!active){
            progressStrip.setVisible(false);
            getCards.show(getContent,getRows.isEmpty()&&loaded&&!sourcesRefreshing?"empty":"list");
            return;
        }
        Sources.Progress p=progress;
        String line,detail="";double fraction=0;
        if(p==null){line=checking.size()==1?checking.iterator().next():checking.size()+" sources";}
        else{
            line=(p.sources()>1?"Source "+p.source()+" of "+p.sources()+" · ":"")+p.repo();
            // Reading the files is most of a first check; downloading the mods chosen, the rest.
            double within=p.total()<=0?0:p.reading()?0.7*p.done()/p.total():0.7+0.3*p.done()/p.total();
            fraction=(p.source()-1+within)/Math.max(1,p.sources());
            if(p.total()>0){
                Sources.Status before=catalog.status().get(p.repo());
                boolean first=before==null||before.checked()==null;
                detail=p.reading()?(first?"First check: reading each file once":"Reading new files")+" ("+p.done()+" of "+p.total()+")"
                    :"Reading the mods' details ("+p.done()+" of "+p.total()+")";
            }
        }
        String title=checking.size()==1?"Checking "+checking.iterator().next()+"…":"Checking sources…";
        checkingTitle.setText(title);checkingLine.setText(line);checkingDetail.setText(detail.isEmpty()?" ":detail);checkingBar.setFraction(fraction);
        stripLine.setText(title+"  "+line);stripDetail.setText(detail);stripBar.setFraction(fraction);
        boolean none=getRows.isEmpty();
        getCards.show(getContent,none?"checking":"list");
        progressStrip.setVisible(!none);
        progressStrip.revalidate();progressStrip.repaint();
    }
    private long getGeneration;
    /** Works out the Get Mods rows (each offering against the installed mods and the map in use) off the event thread. */
    private void recomputeGet(Runnable then){
        long generation=++getGeneration;
        Sources.Catalog c=catalog;Map<String,Sources.Origin> origins=sources.origins();
        PackageInventory.Snapshot installed=st.snapshot;MapPacks.Pack map=st.maps.inUse();
        new SwingWorker<List<Sources.Row>,Void>(){
            @Override protected List<Sources.Row> doInBackground(){return Sources.rows(c,origins,installed,map);}
            @Override protected void done(){
                if(generation!=getGeneration)return;
                try{getRows=get();}catch(Exception ex){getRows=List.of();}
                fillGet();fillMods();updateNav();barShown=null;updateSelectionBar();
                if(then!=null)then.run();
            }
        }.execute();
    }

    /** The Get Mods bar: the mod, where it comes from and its status; Install, Update or Replace, Open on GitHub, README, Release Notes. */
    private JComponent[] getBar(){
        Sources.Row r=selectedGetRow();
        if(r==null)return null;
        Sources.Offering o=r.offering();PackageInventory.Entry e=o.entry();
        List<String> facts=new ArrayList<>();
        facts.add("from "+o.repo());
        facts.add("release "+o.tag()+(o.prerelease()?" (pre-release)":""));
        facts.add(r.status());
        List<String> also=r.plan().stream().filter(p->p!=o).map(p->p.entry().name+" "+p.entry().version).toList();
        if(!also.isEmpty())facts.add("also installs "+String.join(", ",also));
        Sources.Origin origin=sources.origin(e.id);
        if(r.kind()==Sources.Kind.SHIPPED)facts.add("frameworks come with Patchbay updates, so a version published elsewhere isn't used");
        else if(r.replaces())facts.add(r.installable()?"Replace installs this build instead; its updates then come from "+o.repo():"this build isn't used");

        JPanel text=new JPanel();text.setOpaque(false);text.setLayout(new BoxLayout(text,BoxLayout.Y_AXIS));
        ClampedText t=new ClampedText(e.name+"  "+e.version,semibold(15),TEXT,1,true);
        ClampedText d=barDescription(e.description);
        ClampedText f=opening(String.join("  ·  ",facts),ui(12),r.kind()==Sources.Kind.BROKEN?FAULT:MUTED,barExpanded);
        for(JComponent c:List.of(t,d,f))c.setAlignmentX(0);
        text.add(t);text.add(Box.createVerticalStrut(3));text.add(d);text.add(Box.createVerticalStrut(3));text.add(f);
        text.setMinimumSize(new Dimension(80,0));

        FlatButton act=new FlatButton(r.kind()==Sources.Kind.UPDATE?"Update":r.replaces()?"Replace":"Install",Kind.PRIMARY);
        act.setEnabled(r.installable()&&!busy&&loaded);act.addActionListener(x->installRows(List.of(r)));
        FlatButton readme=new FlatButton("README");readme.setEnabled(e.documentation!=null);
        readme.addActionListener(x->{if(e.documentation!=null)openReadme(e);});
        FlatButton notes=new FlatButton("Release Notes");notes.setEnabled(!o.notes().isBlank());
        notes.addActionListener(x->openNotes(o));
        // The release this mod comes from, on the source's GitHub.
        String page=o.releaseUrl();
        FlatButton github=new FlatButton("Open on GitHub");github.setEnabled(page!=null&&!page.isBlank());
        github.addActionListener(x->openLink(page));
        return new JComponent[]{text,buttonGrid(List.of(act,github,readme,notes),List.of("Install","Update","Replace","Open on GitHub","README","Release Notes"))};
    }
    private void openNotes(Sources.Offering o){
        try{
            Path file=o.folder().resolve("release-notes.md");
            Files.writeString(file,o.notes(),java.nio.charset.StandardCharsets.UTF_8);
            reader.showMarkdown(o.release().isBlank()?o.tag():o.release(),"Release notes · "+o.repo(),o.notes(),file,o.folder());
            rootCards.show(root,"reader");
        }catch(IOException ex){setStatus("The release notes couldn't be shown: "+ex.getMessage());}
    }

    private record Installed(List<String> done,List<String> failed,Map<String,Sources.Origin> origins){}
    /** Install / Update / Update All: each row's plan (prerequisites first), asked once, then checked and
     *  installed as Install from File… does; each mod's origin is recorded. */
    private void installRows(List<Sources.Row> rows){
        if(busy||!loaded||rows.isEmpty())return;
        LinkedHashMap<Long,Sources.Offering> steps=new LinkedHashMap<>();
        for(Sources.Row r:rows)for(Sources.Offering o:r.plan())steps.putIfAbsent(o.asset(),o);
        if(steps.isEmpty())return;
        List<String> lines=new ArrayList<>(),extra=new ArrayList<>();
        Set<Long> chosen=new HashSet<>();for(Sources.Row r:rows)chosen.add(r.offering().asset());
        for(Sources.Offering o:steps.values()){
            PackageInventory.Entry have=st.snapshot.find(o.id());
            String line=o.entry().name+" "+(have!=null?have.version+" → ":"")+o.entry().version+" from "+o.repo();
            (chosen.contains(o.asset())?lines:extra).add(line);
        }
        boolean update=rows.stream().allMatch(r->r.kind()==Sources.Kind.UPDATE);
        boolean replace=rows.size()==1&&rows.get(0).replaces();
        String verb=update?"Update":replace?"Replace":"Install";
        String title=rows.size()==1?verb+" "+rows.get(0).offering().entry().name+"?":verb+" "+rows.size()+" mods?";
        String detail=String.join("\n",lines)+(extra.isEmpty()?"":"\n\nAlso installs:\n"+String.join("\n",extra));
        if(replace){
            Sources.Row r=rows.get(0);Sources.Origin was=sources.origin(r.offering().id());
            detail="The installed "+r.offering().entry().name+" "+st.snapshot.find(r.offering().id()).version
                +(was==null?" (a Non-Patchbay Install)":" from "+was.repo())+" is replaced by "+r.offering().entry().version+" from "+r.offering().repo()+"."
                +(extra.isEmpty()?"":"\n\nAlso installs:\n"+String.join("\n",extra));
        }
        if(!PromptDialog.confirm(frame,title,detail,replace?"Its updates then come from "+rows.get(0).offering().repo()+". Ticks and settings stay."
            :"Each mod is checked against your Bitwig first. Ticks and settings stay"+(update?".":"; new mods start ticked."),verb))return;
        Path mods=service.paths().mods;
        List<Sources.Offering> go=List.copyOf(steps.values());
        runAsync((update?"Updating ":"Installing ")+(go.size()==1?go.get(0).entry().name:go.size()+" mods"),false,()->{
            Files.createDirectories(mods);
            ModInstaller.removeLeftovers(mods);
            List<String> done=new ArrayList<>(),failed=new ArrayList<>();
            Map<String,Sources.Origin> origins=new LinkedHashMap<>();
            Set<String> blocked=new HashSet<>();
            int step=0;
            for(Sources.Offering o:go){
                String name=o.entry().name;
                step++;
                if(o.entry().requires.keySet().stream().anyMatch(blocked::contains)){failed.add(name+" wasn't installed: a mod it needs failed");blocked.add(o.id());continue;}
                try{
                    // The whole ZIP is downloaded now (a source check reads only what Get Mods shows).
                    String counter=go.size()>1?" ("+step+" of "+go.size()+")":"";
                    long[] shown={-1};
                    sources.fetch(o,bytes->{
                        long percent=o.size()>0?Math.min(100,bytes*100/o.size()):-1;
                        if(percent==shown[0])return;
                        shown[0]=percent;
                        String text="Downloading "+name+counter+(percent>=0?" · "+percent+"%":"")+"…";
                        SwingUtilities.invokeLater(()->setStatus(text));
                    });
                    ModInstaller.Checked c=ModInstaller.check(o.zip(),mods);
                    String sha=GitHub.sha256(o.zip());
                    ModInstaller.install(c,mods);
                    origins.put(o.id(),new Sources.Origin(o.repo(),c.version(),sha));
                    done.add(c.replaces()?name+" ("+c.installedVersion()+" → "+c.version()+")":name+" "+c.version());
                }catch(IOException ex){failed.add(name+" can't be installed: "+ex.getMessage());blocked.add(o.id());}
            }
            return new Installed(done,failed,origins);
        },r->{
            for(var e:r.origins().entrySet()){
                try{sources.setOrigin(e.getKey(),e.getValue());}catch(IOException ex){setStatus("Where "+e.getKey()+" came from couldn't be saved: "+ex.getMessage());}
            }
            List<String> parts=new ArrayList<>();
            if(!r.done().isEmpty())parts.add((update?"Updated ":"Installed ")+String.join(", ",r.done()));
            parts.addAll(r.failed());
            String summary=String.join(". ",parts)+".";
            setStatus(summary);
            readEverything(false,()->setStatus(summary));
        });
    }

    /** Add Source…: a public repository, after the warning (shown once: when it is added). */
    private void addSource(){
        if(busy)return;
        String pasted=PromptDialog.input(frame,"Add Source","Paste a public GitHub repository: owner/repo, or its github.com address.","","Next");
        if(pasted==null||pasted.isBlank())return;
        String repo=GitHub.repo(pasted);
        if(repo==null){setStatus("\""+pasted.strip()+"\" isn't owner/repo or a GitHub address.");return;}
        if(sources.source(repo)!=null){setStatus(repo+" is already a source.");return;}
        runAsync("Looking up "+repo,false,()->Sources.checkPublic(repo),owner->{
            if(!PromptDialog.confirm(frame,"Add "+repo+"?",SOURCE_WARNING,"Owner: "+owner+"\nhttps://github.com/"+repo,"Add Source"))return;
            try{sources.add(repo);}catch(IOException ex){setStatus("The source couldn't be added: "+ex.getMessage());return;}
            // Checked at once: its mods appear when the check finishes.
            checkSources(Set.of(repo),false);
            Switch added=sourceSwitches.get(repo.toLowerCase(Locale.ROOT));
            if(added!=null)added.requestFocusInWindow();
        });
    }
    private void removeSource(Sources.Source s){
        if(busy||s.builtIn())return;
        long fromIt=sources.origins().values().stream().filter(o->o.repo().equalsIgnoreCase(s.repo())).count();
        if(!PromptDialog.confirm(frame,"Remove "+s.repo()+"?",
            fromIt==0?"Its mods are no longer listed.":"Its mods are no longer listed. The "+fromIt+(fromIt==1?" mod":" mods")+" installed from it stay, without updates.",
            null,"Remove Source"))return;
        try{sources.remove(s.repo());}catch(IOException ex){setStatus("The source couldn't be removed: "+ex.getMessage());return;}
        fillSources();refreshSources(false,true);
        setStatus("Removed "+s.repo()+".");
    }
    /** A source's right-click menu (also Shift+F10 or the menu key on its switch). */
    private JPopupMenu sourceMenu(Sources.Source s){
        JPopupMenu menu=popupMenu();
        boolean running=checking.contains(s.repo());
        menu.add(menuItem("Check Now",!s.on()?"Can't: it is turned off":running?"Can't: it is being checked":null,s.on()&&!running,()->checkSources(Set.of(s.repo()),false)));
        menu.add(menuItem("Open on GitHub",null,true,()->openLink("https://github.com/"+s.repo())));
        menu.add(menuRule());
        menu.add(menuItem(s.prereleases()?"Leave Out Pre-releases":"Include Pre-releases",s.on()?null:"Can't: it is turned off",s.on()&&!busy,
            ()->changeSource(new Sources.Source(s.repo(),s.on(),!s.prereleases()))));
        menu.add(menuItem("Remove Source…",s.builtIn()?"Can't: the built-in source can only be turned off":null,!s.builtIn()&&!busy,()->removeSource(s)));
        sourceMenuOpen=true;
        menu.addPopupMenuListener(new javax.swing.event.PopupMenuListener(){
            @Override public void popupMenuWillBecomeVisible(javax.swing.event.PopupMenuEvent e){}
            @Override public void popupMenuWillBecomeInvisible(javax.swing.event.PopupMenuEvent e){closed();}
            @Override public void popupMenuCanceled(javax.swing.event.PopupMenuEvent e){closed();}
            private void closed(){
                if(!sourceMenuOpen)return;
                sourceMenuOpen=false;
                // After the chosen item has run (it may refill the rows itself).
                SwingUtilities.invokeLater(()->{if(sourceRowsWaiting&&page==Page.SETTINGS)fillSourceRows();});
            }
        });
        return menu;
    }
    private void changeSource(Sources.Source changed){
        try{sources.set(changed);}catch(IOException ex){setStatus("The source couldn't be saved: "+ex.getMessage());return;}
        fillSources();
        // Turned on, or its pre-release choice changed: checked at once; turned off: its mods leave the list.
        checkSources(changed.on()?Set.of(changed.repo()):Set.of(),!changed.on());
    }

    // ---- Remove Mod, Track updates from… (the Installed Mods page's right-click menu) ----
    /** Why a mod can't be removed: an installed mod needs it (the rule Disable follows), or Bitwig is running. */
    private String whyNotRemove(PackageInventory.Entry e){
        if(e.id==null)return "it has no mod ID";
        if(sessionRunning)return "Bitwig is running";
        List<String> by=new ArrayList<>();
        for(PackageInventory.Entry other:st.snapshot.entries())
            if(other!=e&&other.id!=null&&!isDisabled(other)&&other.requires.containsKey(e.id))by.add(other.name);
        if(!by.isEmpty())return "needed by "+(by.size()<=2?String.join(" and ",by):by.get(0)+" and "+(by.size()-1)+" more");
        return null;
    }
    private void removeMod(PackageInventory.Entry e){
        String why=whyNotRemove(e);
        if(busy)return;
        if(why!=null){setStatus(e.name+" can't be removed: "+why+".");return;}
        if(!PromptDialog.confirm(frame,"Remove "+e.name+"?","Deletes "+service.paths().mods.relativize(e.directory)+" from mods.",
            "Its settings and data stay in the settings folder, so adding it again brings them back.","Remove Mod"))return;
        Path mods=service.paths().mods;String id=e.id,name=e.name;
        runAsync("Removing "+name,false,()->{ModInstaller.remove(id,mods);return id;},removed->{
            try{if(sources.origin(removed)!=null)sources.setOrigin(removed,null);}catch(IOException ex){setStatus("Its source record couldn't be removed: "+ex.getMessage());}
            String summary="Removed "+name+"; its settings stay.";
            setStatus(summary);
            readEverything(false,()->setStatus(summary));
        });
    }
    private void trackUpdates(PackageInventory.Entry e){
        List<String> repos=Sources.offering(catalog,e.id);
        if(repos.isEmpty()){setStatus("None of your sources has "+e.name+": add one in Settings › Sources first.");return;}
        String detail="Updates to "+e.name+" will be offered from this source only.";
        String note="It stays as it is until you choose Update on Mods › Installed.";
        String repo=repos.size()==1
            ?(PromptDialog.confirm(frame,"Track updates from "+repos.get(0)+"?",detail,note,"Track Updates")?repos.get(0):null)
            :PromptDialog.choose(frame,"Track updates for "+e.name,detail,note,repos,"Track Updates");
        if(repo==null)return;
        try{sources.setOrigin(e.id,new Sources.Origin(repo,e.version,""));}
        catch(IOException ex){setStatus("The choice couldn't be saved: "+ex.getMessage());return;}
        recomputeGet(null);
        setStatus("Updates to "+e.name+" now come from "+repo+".");
    }

    // =====================================================================================
    // Devices: device files from sources, links and the user's own Device Folders ({@link Devices})
    // =====================================================================================
    private JComponent buildDevicesPage(){
        devicesTable.setDefaultRenderer(Object.class,new Cell((c,row,col)->styleDevice(c,devicesModel.get(row),col)));
        devicesTable.nameColumn=0;
        devicesTable.columns("devices",ListTable.FIT,ListTable.FILL,ListTable.FIT,ListTable.FIT,ListTable.FIT,ListTable.FIT);
        devicesTable.actionColumn=5;
        devicesTable.hasAction=row->deviceUpdate(devicesModel.get(row))!=null;
        devicesTable.onAction=row->{Devices.Row u=deviceUpdate(devicesModel.get(row));if(u!=null&&!busy)installDeviceRows(List.of(u));};
        devicesTable.getSelectionModel().addListSelectionListener(e->{if(!e.getValueIsAdjusting())updateSelectionBar();});
        installBarMenu(devicesTable);
        devicesTable.getAccessibleContext().setAccessibleDescription("Installed devices. Enter shows a device's options; Escape hides them.");
        devicesSearch.getDocument().addDocumentListener(new DocumentListener(){
            public void insertUpdate(DocumentEvent e){fillDevices();}public void removeUpdate(DocumentEvent e){fillDevices();}public void changedUpdate(DocumentEvent e){fillDevices();}
        });
        devicesSearch.setMaximumSize(new Dimension(250,CONTROL_HEIGHT));
        Dimension showSize=new Dimension(devicesShow.getPreferredSize().width+18,CONTROL_HEIGHT);
        devicesShow.setPreferredSize(showSize);devicesShow.setMaximumSize(showSize);
        devicesShow.addActionListener(e->fillDevices());
        devicesRefresh.addActionListener(e->{readDevices(()->setStatus("Device folders read again."));});
        deviceFoldersButton.addActionListener(e->deviceFolders());
        deviceLink.addActionListener(e->installDeviceLink());
        devicesUpdateAll.addActionListener(e->installDeviceRows(deviceRows.stream().filter(r->r.kind()==Devices.Kind.UPDATE).toList()));
        devicesUpdateAll.setVisible(false);
        deviceFile.addActionListener(e->chooseDeviceFiles());
        devicesContent.setBackground(WELL);
        devicesContent.add(scroll(devicesTable,WELL),"list");
        devicesContent.add(empty(PageIcons.DEVICES,"No devices yet","Available lists your sources' devices; Device Folders… adds folders of your own."),"empty");
        devicesContent.add(empty(PageIcons.DEVICES,"Framework: Nitro Devices isn't installed","It registers device files with Bitwig: add it to use devices."),"nitro");
        return libraryPage(Page.DEVICES,devicesMeta,List.of(devicesSearch,label("Show",ui(13),MUTED),devicesShow),
            List.of(devicesRefresh,deviceFoldersButton,deviceFile,deviceLink,devicesUpdateAll),devicesContent);
    }
    private JComponent buildGetDevicesPage(){
        getDevicesTable.setDefaultRenderer(Object.class,new Cell((c,row,col)->styleGetDevice(c,getDevicesModel.get(row),col)));
        getDevicesTable.columns("getdevices",ListTable.FILL,ListTable.FIT,ListTable.FIT,ListTable.FIT,ListTable.FIT);
        getDevicesTable.getSelectionModel().addListSelectionListener(e->{if(!e.getValueIsAdjusting())updateSelectionBar();});
        installBarMenu(getDevicesTable);
        getDevicesTable.getAccessibleContext().setAccessibleDescription("Devices from your sources. Enter shows a device's options; Escape hides them.");
        getDevicesSearch.getDocument().addDocumentListener(new DocumentListener(){
            public void insertUpdate(DocumentEvent e){fillGetDevices();}public void removeUpdate(DocumentEvent e){fillGetDevices();}public void changedUpdate(DocumentEvent e){fillGetDevices();}
        });
        getDevicesSearch.setMaximumSize(new Dimension(250,CONTROL_HEIGHT));
        getDevicesSource.addActionListener(e->{if(!fillingSourceFilter)fillGetDevices();});
        Dimension d=new Dimension(180,CONTROL_HEIGHT);getDevicesSource.setPreferredSize(d);getDevicesSource.setMaximumSize(d);
        devicesCheckAll.addActionListener(e->refreshSources(true,false));
        devicesSources.addActionListener(e->showSources());
        getDevicesContent.setBackground(WELL);
        getDevicesContent.add(scroll(getDevicesTable,WELL),"list");
        getDevicesContent.add(empty(PageIcons.DEVICES,"No devices from your sources","A source's devices are the device files (or ZIPs of them) in its releases."),"empty");
        return libraryPage(Page.GET_DEVICES,getDevicesMeta,List.of(getDevicesSearch,label("Source",ui(13),MUTED),getDevicesSource),
            List.of(devicesCheckAll,devicesSources),getDevicesContent);
    }
    private Devices.Found selectedFound(){int r=devicesTable.getSelectedRow();return r<0||r>=devicesModel.items.size()?null:devicesModel.get(r);}
    private Devices.Row selectedDeviceRow(){int r=getDevicesTable.getSelectedRow();return r<0||r>=getDevicesModel.items.size()?null:getDevicesModel.get(r);}
    private long deviceUpdates(){return deviceRows.stream().filter(r->r.kind()==Devices.Kind.UPDATE).count();}
    /** The Available row updating this installed device from its source, or null. */
    private Devices.Row deviceUpdate(Devices.Found f){
        if(f==null||f.record()==null||f.record().link())return null;
        for(Devices.Row r:deviceRows)
            if(r.kind()==Devices.Kind.UPDATE&&r.offering().key().equals(f.key())&&r.offering().repo().equalsIgnoreCase(f.record().repo()))return r;
        return null;
    }
    private static String from(Devices.Found f){
        return f.record()==null?f.folder().toString():f.record().link()?"A link":f.record().repo();
    }

    private void styleDevice(Cell c,Devices.Found f,int col){
        boolean off=f.skipped()!=null;
        switch(col){
            case 0->{c.a=f.meta().kind()+": ";c.ca=off?DIM:MUTED;c.b=f.meta().name();c.cb=off?DIM:TEXT;c.fb=ui(14);}
            case 1->{
                // As on Mods: a note first ("not used"), then the description.
                String d=f.meta().description();
                c.a=off?"Not used"+(d.isBlank()?"":"  ·  "):"";c.ca=FAULT;c.fa=ui(13);
                c.b=d;c.cb=off?DIM:MUTED;c.fb=ui(13);
            }
            case 2->{
                c.a=f.record()==null||f.record().link()?"":Devices.shown(f.record().version());c.ca=off?DIM:MUTED;c.fa=ui(13);
                Devices.Row u=deviceUpdate(f);
                if(u!=null){c.b="  → "+Devices.shown(u.offering().version());c.cb=ACCENT;c.fb=ui(13);}
            }
            case 3->{c.a=f.meta().creator();c.ca=off?DIM:MUTED;c.fa=ui(13);}
            case 4->{c.a=f.record()==null?"Non-Patchbay Install":f.record().fromFile()?"From a file":f.record().link()?"From a link":"";c.ca=DIM;c.fa=ui(13);
                c.b=f.record()==null?"":f.record().link()?"":f.record().repo();c.cb=off?DIM:MUTED;c.fb=ui(13);}
            case 5->{if(deviceUpdate(f)!=null){c.button="Update";c.buttonEnabled=!busy&&loaded;}}
            default->{}
        }
    }
    private void styleGetDevice(Cell c,Devices.Row r,int col){
        Devices.Offering o=r.offering();
        boolean quiet=r.kind()==Devices.Kind.NEEDS||r.kind()==Devices.Kind.UNAVAILABLE;
        switch(col){
            case 0->{c.a=o.meta().kind()+": ";c.ca=quiet?DIM:MUTED;c.b=o.meta().name();c.cb=quiet?DIM:TEXT;c.fb=ui(14);}
            case 1->{c.a=o.meta().creator();c.ca=quiet?DIM:MUTED;c.fa=ui(13);}
            case 2->{c.a=o.repo();c.ca=quiet?DIM:MUTED;c.fa=ui(13);}
            case 3->{c.a=Devices.shown(o.version());c.ca=quiet?DIM:MUTED;c.fa=ui(13);if(o.prerelease()){c.b="  pre-release";c.cb=DIM;c.fb=ui(12);}}
            case 4->{c.a=r.status();c.fa=ui(13);
                c.ca=switch(r.kind()){case UPDATE->ACCENT;case INSTALL,INSTALLED->TEXT;case REPLACE,YOURS->MUTED;default->DIM;};}
            default->{}
        }
    }

    private long devicesGeneration;
    private Runnable devicesPending;private boolean devicesAgain;
    /** Reads Device Folders (each file's header) off the event thread, then works out Available against it. */
    private void readDevices(Runnable then){
        if(devicesReading){devicesAgain=true;if(then!=null)devicesPending=then;return;}
        devicesReading=true;
        long generation=++devicesGeneration;
        Path mods=service.paths().mods;
        Devices.Catalog c=deviceCatalog;PackageInventory.Snapshot installed=st.snapshot;String bitwig=st.maps.installedVersion();
        record Read(List<Devices.Found> found,List<Devices.Row> rows,boolean nitro){}
        new SwingWorker<Read,Void>(){
            @Override protected Read doInBackground() throws Exception {
                FolderListConfig config=DeviceFoldersTool.config(mods);
                List<Devices.Found> f=devices.scan(config==null?List.of():config.scanned());
                return new Read(f,Devices.rows(c,f,installed,bitwig,config!=null),config!=null);
            }
            @Override protected void done(){
                devicesReading=false;
                if(generation==devicesGeneration)try{
                    Read r=get();found=r.found();deviceRows=r.rows();nitroInstalled=r.nitro();
                }catch(Exception ex){setStatus("The device folders couldn't be read: "+cause(ex).getMessage());}
                fillDevices();fillGetDevices();updateNav();barShown=null;updateSelectionBar();
                if(then!=null)then.run();
                if(devicesAgain){devicesAgain=false;Runnable next=devicesPending;devicesPending=null;readDevices(next);}
            }
        }.execute();
    }
    private boolean nitroInstalled=true;
    private void fillDevices(){
        String q=devicesSearch.getText().strip().toLowerCase(Locale.ROOT),which=String.valueOf(devicesShow.getSelectedItem());
        List<Devices.Found> rows=new ArrayList<>();
        for(Devices.Found f:found){
            if("From sources".equals(which)&&(f.record()==null||f.record().link()))continue;
            if("From links".equals(which)&&(f.record()==null||!f.record().link()))continue;
            if("Non-Patchbay Installs".equals(which)&&f.record()!=null)continue;
            if("Not used".equals(which)&&f.skipped()==null)continue;
            String hay=(f.meta().name()+" "+f.meta().kind()+" "+f.meta().category()+" "+f.meta().creator()+" "+f.file()+" "+from(f)).toLowerCase(Locale.ROOT);
            if(!q.isEmpty()&&!hay.contains(q))continue;
            rows.add(f);
        }
        rows.sort(Comparator.comparing((Devices.Found f)->f.meta().name(),TextOrder::compareHumanText).thenComparing(f->f.file().toString()));
        Devices.Found keep=selectedFound();
        devicesModel.set(rows);
        reselect(devicesTable,keep==null?-1:indexOf(rows,f->f.file().equals(keep.file())));
        long fromSources=found.stream().filter(f->f.record()!=null&&!f.record().link()).count(),unused=found.stream().filter(f->f.skipped()!=null).count();
        long updates=deviceUpdates();
        devicesMeta.setText(found.size()+(found.size()==1?" device":" devices")+" · "+fromSources+" from sources"
            +(unused>0?" · "+unused+" not used":"")+(updates>0?" · "+updates+(updates==1?" update":" updates"):""));
        devicesUpdateAll.setText(updates>1?"Update All ("+updates+")":"Update All");
        devicesUpdateAll.setVisible(updates>0);
        devicesCards.show(devicesContent,!nitroInstalled?"nitro":found.isEmpty()&&loaded?"empty":"list");
        updateTabs();
    }
    private void fillGetDevices(){
        List<String> items=new ArrayList<>();items.add(ALL_SOURCES);
        for(Sources.Source s:sources.sources())if(s.on())items.add(s.repo());
        String chosen=String.valueOf(getDevicesSource.getSelectedItem());
        List<String> now=new ArrayList<>();for(int i=0;i<getDevicesSource.getItemCount();i++)now.add(getDevicesSource.getItemAt(i));
        if(!now.equals(items)){
            fillingSourceFilter=true;
            try{getDevicesSource.removeAllItems();for(String i:items)getDevicesSource.addItem(i);getDevicesSource.setSelectedItem(keep(chosen,items)?chosen:ALL_SOURCES);}
            finally{fillingSourceFilter=false;}
        }
        String from=String.valueOf(getDevicesSource.getSelectedItem()),q=getDevicesSearch.getText().strip().toLowerCase(Locale.ROOT);
        List<Devices.Row> rows=new ArrayList<>();
        for(Devices.Row r:deviceRows){
            Devices.Offering o=r.offering();
            if(!ALL_SOURCES.equals(from)&&!o.repo().equalsIgnoreCase(from))continue;
            String hay=(o.meta().name()+" "+o.meta().kind()+" "+o.meta().category()+" "+o.meta().creator()+" "+o.repo()+" "+o.file()+" "+o.description()).toLowerCase(Locale.ROOT);
            if(!q.isEmpty()&&!hay.contains(q))continue;
            rows.add(r);
        }
        rows.sort(Comparator.comparing((Devices.Row r)->r.offering().meta().name(),TextOrder::compareHumanText).thenComparing(r->r.offering().repo().toLowerCase(Locale.ROOT)));
        Devices.Row keep=selectedDeviceRow();
        getDevicesModel.set(rows);
        reselect(getDevicesTable,keep==null?-1:indexOf(rows,r->r.offering().key().equals(keep.offering().key())&&r.offering().repo().equalsIgnoreCase(keep.offering().repo())));
        int on=(int)sources.sources().stream().filter(Sources.Source::on).count();
        getDevicesMeta.setText(deviceRows.size()+(deviceRows.size()==1?" device":" devices")+" from "+on+(on==1?" source":" sources")
            +(sourcesRefreshing?" · checking…":""));
        getDevicesCards.show(getDevicesContent,deviceRows.isEmpty()&&loaded&&!sourcesRefreshing?"empty":"list");
        updateTabs();
    }

    /** The Devices bar: the device, its file and where it came from; Update, Remove, Open Folder, Open on GitHub. */
    private JComponent[] devicesBar(){
        Devices.Found f=selectedFound();
        if(f==null)return null;
        Devices.Record rec=f.record();
        List<String> facts=new ArrayList<>();
        if(rec==null)facts.add("Non-Patchbay Install");
        facts.add(f.file().toString());
        if(rec==null)facts.add("Patchbay doesn't change it");
        else if(rec.link())facts.add("installed from a link ("+rec.url()+"): no updates");
        else facts.add("from "+rec.repo()+" · release "+Devices.shown(rec.version()));
        if(!f.meta().creator().isEmpty())facts.add("by "+f.meta().creator());
        if(!f.meta().bitwig().isEmpty())facts.add("saved with Bitwig "+f.meta().bitwig());
        if(f.skipped()!=null)facts.add("not used: "+f.skipped()+" comes first in Device Folders");
        JPanel text=new JPanel();text.setOpaque(false);text.setLayout(new BoxLayout(text,BoxLayout.Y_AXIS));
        ClampedText t=new ClampedText(f.meta().kind()+": "+f.meta().name(),semibold(15),TEXT,1,true);
        ClampedText d=barDescription(f.meta().description());
        ClampedText x=opening(String.join("  ·  ",facts),ui(12),f.skipped()!=null?FAULT:MUTED,barExpanded);
        for(JComponent c:List.of(t,d,x))c.setAlignmentX(0);
        text.add(t);text.add(Box.createVerticalStrut(3));text.add(d);text.add(Box.createVerticalStrut(3));text.add(x);
        text.setMinimumSize(new Dimension(80,0));
        List<FlatButton> buttons=new ArrayList<>();
        Devices.Row u=deviceUpdate(f);
        if(u!=null){FlatButton up=new FlatButton("Update",Kind.PRIMARY);up.setEnabled(!busy&&loaded);up.addActionListener(y->installDeviceRows(List.of(u)));buttons.add(up);}
        FlatButton remove=new FlatButton("Remove…");remove.setEnabled(rec!=null&&!busy&&!sessionRunning);remove.addActionListener(y->removeDevice(f));
        if(rec==null)remove.setToolTipText("Can't: it is a Non-Patchbay Install, which Patchbay doesn't change");
        FlatButton open=new FlatButton("Open Folder");open.addActionListener(y->openFolder(f.file().getParent()));
        buttons.add(remove);buttons.add(open);
        if(rec!=null&&!rec.link()){FlatButton gh=new FlatButton("Open on GitHub");gh.addActionListener(y->openLink("https://github.com/"+rec.repo()+"/releases"));buttons.add(gh);}
        return new JComponent[]{text,buttonGrid(buttons,List.of("Update","Remove…","Open Folder","Open on GitHub"))};
    }
    /** The Available bar: the device, its release and status; Install, Update or Replace, Open on GitHub, Preview, Release Notes. */
    private JComponent[] getDevicesBar(){
        Devices.Row r=selectedDeviceRow();
        if(r==null)return null;
        Devices.Offering o=r.offering();
        List<String> facts=new ArrayList<>();
        facts.add("from "+o.repo());
        facts.add("release "+o.tag()+(o.prerelease()?" (pre-release)":""));
        facts.add(o.path().isEmpty()?o.file():o.file()+" in "+o.assetName());
        if(!o.meta().creator().isEmpty())facts.add("by "+o.meta().creator());
        if(!o.meta().bitwig().isEmpty())facts.add("saved with Bitwig "+o.meta().bitwig());
        facts.add(r.status());
        JPanel text=new JPanel();text.setOpaque(false);text.setLayout(new BoxLayout(text,BoxLayout.Y_AXIS));
        ClampedText t=new ClampedText(o.meta().kind()+": "+o.meta().name(),semibold(15),TEXT,1,true);
        ClampedText d=barDescription(o.description());
        ClampedText x=opening(String.join("  ·  ",facts),ui(12),MUTED,barExpanded);
        for(JComponent c:List.of(t,d,x))c.setAlignmentX(0);
        text.add(t);text.add(Box.createVerticalStrut(3));text.add(d);text.add(Box.createVerticalStrut(3));text.add(x);
        text.setMinimumSize(new Dimension(80,0));
        FlatButton act=new FlatButton(r.kind()==Devices.Kind.UPDATE?"Update":r.kind()==Devices.Kind.REPLACE?"Replace":"Install",Kind.PRIMARY);
        act.setEnabled(r.installable()&&!busy&&loaded);act.addActionListener(y->installDeviceRows(List.of(r)));
        FlatButton github=new FlatButton("Open on GitHub");github.setEnabled(!o.releaseUrl().isBlank());github.addActionListener(y->openLink(o.releaseUrl()));
        String preview=previewLink(o);
        FlatButton pre=new FlatButton("Preview");pre.setEnabled(preview!=null);pre.addActionListener(y->openLink(preview));
        FlatButton notes=new FlatButton("Release Notes");notes.setEnabled(!o.notes().isBlank());notes.addActionListener(y->openDeviceNotes(o));
        return new JComponent[]{text,buttonGrid(List.of(act,github,pre,notes),List.of("Install","Update","Replace","Open on GitHub","Preview","Release Notes"))};
    }
    /** The manifest's preview: a web address, or the name of a file in the same release. */
    private String previewLink(Devices.Offering o){
        String p=o.extra().preview();
        if(p.isBlank())return null;
        if(p.toLowerCase(Locale.ROOT).startsWith("https://"))return p;
        String base=o.url().substring(0,Math.max(0,o.url().lastIndexOf('/')+1));
        return base.isEmpty()?null:base+java.net.URLEncoder.encode(p,java.nio.charset.StandardCharsets.UTF_8).replace("+","%20");
    }
    private void openDeviceNotes(Devices.Offering o){
        try{
            Path folder=devices.cache;Files.createDirectories(folder);
            Path file=folder.resolve("release-notes.md");
            Files.writeString(file,o.notes(),java.nio.charset.StandardCharsets.UTF_8);
            reader.showMarkdown(o.release().isBlank()?o.tag():o.release(),"Release notes · "+o.repo(),o.notes(),file,folder);
            rootCards.show(root,"reader");
        }catch(IOException ex){setStatus("The release notes couldn't be shown: "+ex.getMessage());}
    }

    private record DevicesInstalled(List<String> done,List<String> failed){}
    /** Install / Update / Replace / Update All for devices: asked once, each file downloaded (an asset once),
     *  checked to be a device file and put in the folder for its kind (Settings › Device folders). */
    private void installDeviceRows(List<Devices.Row> rows){
        if(busy||!loaded||rows.isEmpty())return;
        FolderListConfig config=DeviceFoldersTool.config(service.paths().mods);
        if(config==null){setStatus("Devices need Framework: Nitro Devices: add it first.");return;}
        boolean update=rows.stream().allMatch(r->r.kind()==Devices.Kind.UPDATE);
        boolean replace=rows.size()==1&&rows.get(0).kind()==Devices.Kind.REPLACE;
        String verb=update?"Update":replace?"Replace":"Install";
        List<String> lines=new ArrayList<>();
        for(Devices.Row r:rows)lines.add(r.offering().meta().name()+" "+(r.kind()==Devices.Kind.UPDATE?r.status().substring("Update ".length()):Devices.shown(r.offering().version()))+" from "+r.offering().repo());
        String title=rows.size()==1?verb+" "+rows.get(0).offering().meta().name()+"?":verb+" "+rows.size()+" devices?";
        String note=replace?"The copy installed before is removed; this one's updates come from "+rows.get(0).offering().repo()+"."
            :"Devices run inside Bitwig. Each file is checked to be a Bitwig device file, not what it does. Used from the next Load.";
        if(!PromptDialog.confirm(frame,title,String.join("\n",lines),note,verb))return;
        List<Devices.Row> go=List.copyOf(rows);List<Devices.Found> now=found;
        runAsync((update?"Updating ":"Installing ")+(go.size()==1?go.get(0).offering().meta().name():go.size()+" devices"),false,()->{
            List<String> done=new ArrayList<>(),failed=new ArrayList<>();
            Map<Long,Path> fetched=new HashMap<>();
            for(Devices.Row r:go){
                Devices.Offering o=r.offering();
                try{
                    Devices.Found replacing=r.kind()==Devices.Kind.REPLACE?now.stream().filter(f->f.record()!=null&&f.key().equals(o.key())).findFirst().orElse(null):null;
                    failed.addAll(devices.install(o,fetched,replacing,bytes->{}).notes());
                    done.add(o.meta().name()+" "+Devices.shown(o.version()));
                }catch(IOException ex){failed.add(o.meta().name()+" can't be installed: "+ex.getMessage());}
            }
            for(Path f:fetched.values())Files.deleteIfExists(f);
            devices.prune();
            return new DevicesInstalled(done,failed);
        },r->{
            List<String> parts=new ArrayList<>();
            if(!r.done().isEmpty())parts.add((update?"Updated ":"Installed ")+String.join(", ",r.done())+"; used from the next Load");
            parts.addAll(r.failed());
            String summary=String.join(". ",parts)+".";
            setStatus(summary);
            runToolChecks(null);readDevices(()->setStatus(summary));
        });
    }
    private void removeDevice(Devices.Found f){
        if(busy||f.record()==null)return;
        if(sessionRunning){setStatus("Close Bitwig first: it may be using "+f.meta().name()+".");return;}
        if(!PromptDialog.confirm(frame,"Remove "+f.meta().name()+"?","Deletes "+f.file()+".",
            f.record().link()?"Installing it from the link again brings it back.":"Install it from Available to bring it back.","Remove"))return;
        Devices.Record rec=f.record();
        runAsync("Removing "+f.meta().name(),false,()->{
            devices.remove(rec);
            devices.prune();
            return rec;
        },x->{String s="Removed "+f.meta().name()+"; used from the next Load.";setStatus(s);runToolChecks(null);readDevices(()->setStatus(s));});
    }
    /** Devices › Install from Link…: a device file, its GitHub page, or a ZIP of device files. */
    private void installDeviceLink(){
        if(busy||!loaded)return;
        FolderListConfig config=DeviceFoldersTool.config(service.paths().mods);
        if(config==null){setStatus("Devices need Framework: Nitro Devices: add it first.");return;}
        String pasted=askForLink("a device file (.bwdevice, .bwmodule or .bwmodulator), its page on GitHub, or a ZIP of device files","Devices");
        if(pasted==null)return;
        runAsync("Downloading "+pasted.strip(),false,()->{
            Devices.LinkResult r=devices.installLink(pasted);
            devices.prune();
            return r;
        },r->{
            String s="Installed "+String.join(", ",r.installed())+" from the link; used from the next Load."+(r.notes().isEmpty()?"":" "+String.join(". ",r.notes())+".");
            setStatus(s);runToolChecks(null);readDevices(()->setStatus(s));
        });
    }
    /** Mods › Install from Link…: a mod's ZIP, checked as Install from File… checks one. Its updates never come from a source. */
    private void installModLink(){
        if(busy||!loaded)return;
        String pasted=askForLink("a mod's ZIP file, or its page on GitHub","Mods");
        if(pasted==null)return;
        String url=GitHub.fileLink(pasted);
        Path mods=service.paths().mods,zip=sources.dir.resolve("link.zip");
        runAsync("Downloading "+url,false,()->{
            GitHub.download(url,zip,Sources.MAX_ZIP,null);
            Files.createDirectories(mods);ModInstaller.removeLeftovers(mods);
            return ModInstaller.check(zip,mods);
        },c->{
            if(c.replaces()&&!PromptDialog.confirm(frame,"Replace "+c.name()+"?",c.name()+" "+c.installedVersion()+" → "+c.version()+" from the link",
                Sources.SHIPPED.contains(c.id())?frameworkReplaceNote(c.name()):"Its ticks and settings stay; it then gets no updates from a source.","Replace")){setStatus("Kept "+c.name()+" as installed.");return;}
            runAsync("Adding "+c.name(),false,()->{
                String sha=GitHub.sha256(zip);
                ModInstaller.install(c,mods);
                Files.deleteIfExists(zip);
                return sha;
            },sha->{
                try{sources.setOrigin(c.id(),new Sources.Origin(Sources.LINK+url,c.version(),sha));}
                catch(IOException ex){setStatus("Where "+c.name()+" came from couldn't be saved: "+ex.getMessage());}
                String s=(c.replaces()?"Replaced ":"Added ")+c.name()+" "+c.version()+" from the link.";
                setStatus(s);readEverything(false,()->setStatus(s));
            });
        });
    }

    // =====================================================================================
    // Themes, Fonts, Icons: Framework: Themes' themes, font sets and icon sets ({@link Themes})
    // =====================================================================================
    /**
     * The two pages of one of Framework: Themes' kinds (themes, font sets, icon sets), as every Library kind's:
     * Installed lists what is in the framework's theme folders, Available what the sources offer. A theme with
     * fonts or icons of its own is listed under Themes; a folder with fonts and icons but no theme under Fonts.
     * Patchbay installs, updates and removes them; choosing one stays in Bitwig (Settings › Appearance).
     */
    private final class ThemePages {
        final Themes.Part part;final Page installed,available;final String one,many;
        /** The page's icon, for its empty states. */
        final PageIcons partIcon;
        final JTextField search,getSearch;
        final JComboBox<String> show=combo(new String[]{"All","From sources","From links and files","Non-Patchbay Installs","Not used"});
        final JComboBox<String> getSource=combo(new String[]{ALL_SOURCES});
        final FlatButton refresh=new FlatButton("Refresh"),fromFile=new FlatButton("Install from File…"),fromLink=new FlatButton("Install from Link…"),
            updateAll=new FlatButton("Update All",Kind.PRIMARY),checkAll=new FlatButton("Check All"),sourcesButton=new FlatButton("Sources…");
        final JLabel meta=new JLabel(),getMeta=new JLabel();
        final SimpleModel<Themes.Found> model=new SimpleModel<>("Name","Description","Version","Author","From","");
        final ListTable table=new ListTable(model);
        final SimpleModel<Themes.Row> getModel=new SimpleModel<>("Name","Author","Source","Version","Status");
        final ListTable getTable=new ListTable(getModel);
        final CardLayout cards=new CardLayout(),getCards=new CardLayout();
        final JPanel content=new JPanel(cards),getContent=new JPanel(getCards);
        boolean fillingSource;

        ThemePages(Themes.Part part,Page installed,Page available,String one,String many){
            this.part=part;this.installed=installed;this.available=available;this.one=one;this.many=many;
            this.partIcon=part==Themes.Part.FONTS?PageIcons.FONTS:part==Themes.Part.ICONS?PageIcons.ICONS:PageIcons.THEMES;
            search=field("Search "+many+"…");getSearch=field("Search "+many+"…");
        }
        // Every page lists what has its part: a theme's own icons are on Icons too, its fonts on Fonts.
        boolean mine(Themes.Found f){return f.parts().contains(part);}
        boolean mine(Themes.Row r){return r.offering().item().parts().contains(part);}
        List<Themes.Found> found(){return themeFound.stream().filter(this::mine).toList();}
        List<Themes.Row> rows(){return themeRows.stream().filter(this::mine).toList();}
        long updates(){return rows().stream().filter(r->r.kind()==Themes.Kind.UPDATE).count();}
        Themes.Found selected(){int r=table.getSelectedRow();return r<0||r>=model.items.size()?null:model.get(r);}
        Themes.Row selectedRow(){int r=getTable.getSelectedRow();return r<0||r>=getModel.items.size()?null:getModel.get(r);}
        /** The Available row updating this installed one from its source, or null. */
        Themes.Row update(Themes.Found f){
            if(f==null||f.record()==null||!f.record().fromSource())return null;
            for(Themes.Row r:themeRows)
                if(r.kind()==Themes.Kind.UPDATE&&r.offering().key().equals(f.key())&&r.offering().repo().equalsIgnoreCase(f.record().repo()))return r;
            return null;
        }

        JComponent buildInstalled(){
            table.setDefaultRenderer(Object.class,new Cell((c,row,col)->style(c,model.get(row),col)));
            table.nameColumn=0;
            table.columns("themes-"+part.name().toLowerCase(Locale.ROOT),ListTable.FIT,ListTable.FILL,ListTable.FIT,ListTable.FIT,ListTable.FIT,ListTable.FIT);
            table.actionColumn=5;
            table.hasAction=row->update(model.get(row))!=null;
            table.onAction=row->{Themes.Row u=update(model.get(row));if(u!=null&&!busy)installThemeRows(List.of(u));};
            table.getSelectionModel().addListSelectionListener(e->{if(!e.getValueIsAdjusting())updateSelectionBar();});
            installBarMenu(table);
            table.getAccessibleContext().setAccessibleDescription("Installed "+many+". Enter shows one's options; Escape hides them.");
            search.getDocument().addDocumentListener(new DocumentListener(){
                public void insertUpdate(DocumentEvent e){fill();}public void removeUpdate(DocumentEvent e){fill();}public void changedUpdate(DocumentEvent e){fill();}
            });
            search.setMaximumSize(new Dimension(250,CONTROL_HEIGHT));
            Dimension showSize=new Dimension(show.getPreferredSize().width+18,CONTROL_HEIGHT);
            show.setPreferredSize(showSize);show.setMaximumSize(showSize);
            show.addActionListener(e->fill());
            refresh.addActionListener(e->readThemes(()->setStatus("Theme folders read again.")));
            fromFile.addActionListener(e->chooseThemeFiles(this));
            fromLink.addActionListener(e->installThemeLink(this));
            updateAll.addActionListener(e->installThemeRows(rows().stream().filter(r->r.kind()==Themes.Kind.UPDATE).toList()));
            updateAll.setVisible(false);
            content.setBackground(WELL);
            content.add(scroll(table,WELL),"list");
            content.add(empty(partIcon,"No "+many+" yet","Available lists your sources' "+many+"; Install from File… adds one from this computer."),"empty");
            content.add(empty(partIcon,"Framework: Themes isn't installed","It applies themes, fonts and icons in Bitwig: add it to use "+many+"."),"framework");
            return libraryPage(installed,meta,List.of(search,label("Show",ui(13),MUTED),show),List.of(refresh,fromFile,fromLink,updateAll),content);
        }
        JComponent buildAvailable(){
            getTable.setDefaultRenderer(Object.class,new Cell((c,row,col)->styleGet(c,getModel.get(row),col)));
            getTable.columns("getthemes-"+part.name().toLowerCase(Locale.ROOT),ListTable.FILL,ListTable.FIT,ListTable.FIT,ListTable.FIT,ListTable.FIT);
            getTable.getSelectionModel().addListSelectionListener(e->{if(!e.getValueIsAdjusting())updateSelectionBar();});
            installBarMenu(getTable);
            getTable.getAccessibleContext().setAccessibleDescription(Character.toUpperCase(many.charAt(0))+many.substring(1)+" from your sources. Enter shows one's options; Escape hides them.");
            getSearch.getDocument().addDocumentListener(new DocumentListener(){
                public void insertUpdate(DocumentEvent e){fillGet();}public void removeUpdate(DocumentEvent e){fillGet();}public void changedUpdate(DocumentEvent e){fillGet();}
            });
            getSearch.setMaximumSize(new Dimension(250,CONTROL_HEIGHT));
            getSource.addActionListener(e->{if(!fillingSource)fillGet();});
            Dimension d=new Dimension(180,CONTROL_HEIGHT);getSource.setPreferredSize(d);getSource.setMaximumSize(d);
            checkAll.addActionListener(e->refreshSources(true,false));
            sourcesButton.addActionListener(e->showSources());
            getContent.setBackground(WELL);
            getContent.add(scroll(getTable,WELL),"list");
            getContent.add(empty(partIcon,"No "+many+" from your sources","A source's "+many+" are the "+(part==Themes.Part.FONTS?"font files, font sets":part==Themes.Part.ICONS?"icon sets":".bte files, theme folders")+" (or ZIPs of them) in its releases."),"empty");
            return libraryPage(available,getMeta,List.of(getSearch,label("Source",ui(13),MUTED),getSource),List.of(checkAll,sourcesButton),getContent);
        }
        /** What it has, for the bar: "colours, fonts and icons". */
        String has(Set<Themes.Part> parts){
            List<String> out=new ArrayList<>();
            if(parts.contains(Themes.Part.THEME))out.add("colours");
            if(parts.contains(Themes.Part.FONTS))out.add("fonts");
            if(parts.contains(Themes.Part.ICONS))out.add("icons");
            return "has "+(out.size()<=1?String.join("",out):String.join(", ",out.subList(0,out.size()-1))+" and "+out.get(out.size()-1));
        }
        void style(Cell c,Themes.Found f,int col){
            boolean off=f.skipped()!=null;
            switch(col){
                case 0->{c.a=f.name();c.ca=off?DIM:TEXT;}
                case 1->{
                    // As on Mods: a note first (not used), then the description.
                    String d=f.shownDescription(),note=off?"Not used":null;
                    c.a=note==null?"":note+(d.isBlank()?"":"  ·  ");c.ca=off?FAULT:DIM;c.fa=ui(13);
                    c.b=d;c.cb=off?DIM:MUTED;c.fb=ui(13);
                }
                case 2->{
                    c.a=f.record()!=null&&f.record().fromSource()?Devices.shown(f.record().version()):f.version();c.ca=off?DIM:MUTED;c.fa=ui(13);
                    Themes.Row u=update(f);
                    if(u!=null){c.b="  → "+Devices.shown(u.offering().version());c.cb=ACCENT;c.fb=ui(13);}
                }
                case 3->{c.a=f.shownAuthor();c.ca=off?DIM:MUTED;c.fa=ui(13);}
                case 4->{c.a=f.record()==null?"Non-Patchbay Install":!f.record().fromSource()?(f.record().link()?"From a link":"From a file"):"";c.ca=DIM;c.fa=ui(13);
                    c.b=f.record()==null?"":f.record().fromSource()?f.record().repo():"";c.cb=off?DIM:MUTED;c.fb=ui(13);}
                case 5->{if(update(f)!=null){c.button="Update";c.buttonEnabled=!busy&&loaded;}}
                default->{}
            }
        }
        void styleGet(Cell c,Themes.Row r,int col){
            Themes.Offering o=r.offering();
            boolean quiet=r.kind()==Themes.Kind.NEEDS;
            switch(col){
                case 0->{c.a=o.name();c.ca=quiet?DIM:TEXT;}
                case 1->{c.a=o.author();c.ca=quiet?DIM:MUTED;c.fa=ui(13);}
                case 2->{c.a=o.repo();c.ca=quiet?DIM:MUTED;c.fa=ui(13);}
                case 3->{c.a=Devices.shown(o.version());c.ca=quiet?DIM:MUTED;c.fa=ui(13);if(o.prerelease()){c.b="  pre-release";c.cb=DIM;c.fb=ui(12);}}
                case 4->{c.a=r.status();c.fa=ui(13);
                    c.ca=switch(r.kind()){case UPDATE->ACCENT;case INSTALL,INSTALLED->TEXT;case REPLACE,YOURS->MUTED;default->DIM;};}
                default->{}
            }
        }
        void fill(){
            String q=search.getText().strip().toLowerCase(Locale.ROOT),which=String.valueOf(show.getSelectedItem());
            List<Themes.Found> all=found(),rows=new ArrayList<>();
            for(Themes.Found f:all){
                if("From sources".equals(which)&&(f.record()==null||!f.record().fromSource()))continue;
                if("From links and files".equals(which)&&(f.record()==null||f.record().fromSource()))continue;
                if("Non-Patchbay Installs".equals(which)&&f.record()!=null)continue;
                if("Not used".equals(which)&&f.skipped()==null)continue;
                String hay=(f.name()+" "+f.shownAuthor()+" "+f.shownDescription()+" "+f.path()+" "+(f.record()==null?"":f.record().repo())).toLowerCase(Locale.ROOT);
                if(!q.isEmpty()&&!hay.contains(q))continue;
                rows.add(f);
            }
            rows.sort(Comparator.comparing(Themes.Found::name,TextOrder::compareHumanText).thenComparing(f->f.path().toString()));
            Themes.Found keep=selected();
            model.set(rows);
            reselect(table,keep==null?-1:indexOf(rows,f->f.path().equals(keep.path())));
            long fromSources=all.stream().filter(f->f.record()!=null&&f.record().fromSource()).count(),unused=all.stream().filter(f->f.skipped()!=null).count();
            long updates=updates();
            meta.setText(all.size()+" "+(all.size()==1?one:many)+" · "+fromSources+" from sources"
                +(unused>0?" · "+unused+" not used":"")+(updates>0?" · "+updates+(updates==1?" update":" updates"):"")
                +(componentsListed?"":" · Framework: Themes doesn't read the components folder, where Patchbay installs them"));
            meta.setForeground(componentsListed?MUTED:FAULT);
            updateAll.setText(updates>1?"Update All ("+updates+")":"Update All");
            updateAll.setVisible(updates>0);
            cards.show(content,!themesFramework?"framework":all.isEmpty()&&loaded?"empty":"list");
            updateTabs();
        }
        void fillGet(){
            List<String> items=new ArrayList<>();items.add(ALL_SOURCES);
            for(Sources.Source s:sources.sources())if(s.on())items.add(s.repo());
            String chosen=String.valueOf(getSource.getSelectedItem());
            List<String> now=new ArrayList<>();for(int i=0;i<getSource.getItemCount();i++)now.add(getSource.getItemAt(i));
            if(!now.equals(items)){
                fillingSource=true;
                try{getSource.removeAllItems();for(String i:items)getSource.addItem(i);getSource.setSelectedItem(keep(chosen,items)?chosen:ALL_SOURCES);}
                finally{fillingSource=false;}
            }
            String from=String.valueOf(getSource.getSelectedItem()),q=getSearch.getText().strip().toLowerCase(Locale.ROOT);
            List<Themes.Row> all=rows(),rows=new ArrayList<>();
            for(Themes.Row r:all){
                Themes.Offering o=r.offering();
                if(!ALL_SOURCES.equals(from)&&!o.repo().equalsIgnoreCase(from))continue;
                String hay=(o.name()+" "+o.author()+" "+o.repo()+" "+o.asset().name()+" "+o.description()).toLowerCase(Locale.ROOT);
                if(!q.isEmpty()&&!hay.contains(q))continue;
                rows.add(r);
            }
            rows.sort(Comparator.comparing((Themes.Row r)->r.offering().name(),TextOrder::compareHumanText).thenComparing(r->r.offering().repo().toLowerCase(Locale.ROOT)));
            Themes.Row keep=selectedRow();
            getModel.set(rows);
            reselect(getTable,keep==null?-1:indexOf(rows,r->r.offering().key().equals(keep.offering().key())&&r.offering().repo().equalsIgnoreCase(keep.offering().repo())));
            int on=(int)sources.sources().stream().filter(Sources.Source::on).count();
            getMeta.setText(all.size()+" "+(all.size()==1?one:many)+" from "+on+(on==1?" source":" sources")+(sourcesRefreshing?" · checking…":""));
            getCards.show(getContent,all.isEmpty()&&loaded&&!sourcesRefreshing?"empty":"list");
            updateTabs();
        }
        /** The Installed bar: the item, where it is and where it came from; Update, Remove, Open Folder, Open on GitHub. */
        JComponent[] bar(){
            Themes.Found f=selected();
            if(f==null)return null;
            Themes.Record rec=f.record();
            List<String> facts=new ArrayList<>();
            if(rec==null)facts.add("Non-Patchbay Install");
            facts.add(f.path().toString());
            if(rec==null)facts.add("Patchbay doesn't change it");
            else if(rec.link())facts.add("installed from a link ("+rec.url()+"): no updates");
            else if(rec.file())facts.add("installed from a file ("+rec.url()+"): no updates");
            else facts.add("from "+rec.repo()+" · release "+Devices.shown(rec.version()));
            if(!f.shownAuthor().isEmpty())facts.add("by "+f.shownAuthor());
            facts.add(has(f.parts()));
            if(f.skipped()!=null)facts.add("not used: "+f.skipped());
            facts.add("choose it in Bitwig: Settings › Appearance");
            JPanel text=new JPanel();text.setOpaque(false);text.setLayout(new BoxLayout(text,BoxLayout.Y_AXIS));
            ClampedText t=new ClampedText(f.name(),semibold(15),TEXT,1,true);
            ClampedText d=barDescription(f.shownDescription());
            ClampedText x=opening(String.join("  ·  ",facts),ui(12),f.skipped()!=null?FAULT:MUTED,barExpanded);
            for(JComponent c:List.of(t,d,x))c.setAlignmentX(0);
            text.add(t);text.add(Box.createVerticalStrut(3));text.add(d);text.add(Box.createVerticalStrut(3));text.add(x);
            text.setMinimumSize(new Dimension(80,0));
            List<FlatButton> buttons=new ArrayList<>();
            Themes.Row u=update(f);
            if(u!=null){FlatButton up=new FlatButton("Update",Kind.PRIMARY);up.setEnabled(!busy&&loaded);up.addActionListener(y->installThemeRows(List.of(u)));buttons.add(up);}
            FlatButton remove=new FlatButton("Remove…");remove.setEnabled(rec!=null&&!busy);remove.addActionListener(y->removeTheme(this,f));
            if(rec==null)remove.setToolTipText("Can't: it is a Non-Patchbay Install, which Patchbay doesn't change");
            FlatButton open=new FlatButton("Open Folder");open.addActionListener(y->openFolder(Files.isDirectory(f.path())?f.path():f.path().getParent()));
            buttons.add(remove);buttons.add(open);
            if(rec!=null&&rec.fromSource()){FlatButton gh=new FlatButton("Open on GitHub");gh.addActionListener(y->openLink("https://github.com/"+rec.repo()+"/releases"));buttons.add(gh);}
            return new JComponent[]{text,buttonGrid(buttons,List.of("Update","Remove…","Open Folder","Open on GitHub"))};
        }
        /** The Available bar: the item, its release and status; Install, Update or Replace, Open on GitHub, Preview, Release Notes. */
        JComponent[] getBar(){
            Themes.Row r=selectedRow();
            if(r==null)return null;
            Themes.Offering o=r.offering();
            List<String> facts=new ArrayList<>();
            facts.add("from "+o.repo());
            facts.add("release "+o.tag()+(o.prerelease()?" (pre-release)":""));
            facts.add(o.item().loose()?o.item().fonts().size()+" font files"+(o.item().path().isEmpty()?"":" in "+o.asset().name())
                :o.item().path().isEmpty()?o.asset().name():o.item().path().replaceAll("/$","")+" in "+o.asset().name());
            if(!o.author().isEmpty())facts.add("by "+o.author());
            facts.add(has(o.item().parts()));
            facts.add(r.status());
            JPanel text=new JPanel();text.setOpaque(false);text.setLayout(new BoxLayout(text,BoxLayout.Y_AXIS));
            ClampedText t=new ClampedText(o.name(),semibold(15),TEXT,1,true);
            ClampedText d=barDescription(o.description());
            ClampedText x=opening(String.join("  ·  ",facts),ui(12),MUTED,barExpanded);
            for(JComponent c:List.of(t,d,x))c.setAlignmentX(0);
            text.add(t);text.add(Box.createVerticalStrut(3));text.add(d);text.add(Box.createVerticalStrut(3));text.add(x);
            text.setMinimumSize(new Dimension(80,0));
            FlatButton act=new FlatButton(r.kind()==Themes.Kind.UPDATE?"Update":r.kind()==Themes.Kind.REPLACE?"Replace":"Install",Kind.PRIMARY);
            act.setEnabled(r.installable()&&!busy&&loaded);act.addActionListener(y->installThemeRows(List.of(r)));
            FlatButton github=new FlatButton("Open on GitHub");github.setEnabled(!o.releaseUrl().isBlank());github.addActionListener(y->openLink(o.releaseUrl()));
            String preview=themePreview(o);
            FlatButton pre=new FlatButton("Preview");pre.setEnabled(preview!=null);pre.addActionListener(y->openLink(preview));
            FlatButton notes=new FlatButton("Release Notes");notes.setEnabled(!o.notes().isBlank());notes.addActionListener(y->openNotes(o.release().isBlank()?o.tag():o.release(),o.repo(),o.notes(),themes.cache));
            return new JComponent[]{text,buttonGrid(List.of(act,github,pre,notes),List.of("Install","Update","Replace","Open on GitHub","Preview","Release Notes"))};
        }
    }
    private static Themes.Part main(Set<Themes.Part> parts){
        return parts.contains(Themes.Part.THEME)?Themes.Part.THEME:parts.contains(Themes.Part.FONTS)?Themes.Part.FONTS:Themes.Part.ICONS;
    }
    /** The pages of the Library kind {@code p} is in, when it is one of Framework: Themes' (else null). */
    private ThemePages themePages(Page p){
        for(ThemePages t:themePages.values())if(t.installed==p.nav())return t;
        return null;
    }
    private String themePreview(Themes.Offering o){
        String p=o.extra().preview();
        if(p.isBlank())return null;
        if(p.toLowerCase(Locale.ROOT).startsWith("https://"))return p;
        String url=o.asset().url(),base=url.substring(0,Math.max(0,url.lastIndexOf('/')+1));
        return base.isEmpty()?null:base+java.net.URLEncoder.encode(p,java.nio.charset.StandardCharsets.UTF_8).replace("+","%20");
    }
    private void openNotes(String title,String repo,String notes,Path folder){
        try{
            Files.createDirectories(folder);
            Path file=folder.resolve("release-notes.md");
            Files.writeString(file,notes,java.nio.charset.StandardCharsets.UTF_8);
            reader.showMarkdown(title,"Release notes · "+repo,notes,file,folder);
            rootCards.show(root,"reader");
        }catch(IOException ex){setStatus("The release notes couldn't be shown: "+ex.getMessage());}
    }

    private long themesGeneration;
    private Runnable themesPending;private boolean themesAgain,themesReading;
    /** Reads Framework: Themes' theme folders off the event thread, then works out Available against them. */
    private void readThemes(Runnable then){
        if(themesReading){themesAgain=true;if(then!=null)themesPending=then;return;}
        themesReading=true;
        long generation=++themesGeneration;
        Themes.Catalog c=themeCatalog;PackageInventory.Snapshot installed=st.snapshot;
        boolean framework=installed!=null&&installed.find(Themes.FRAMEWORK)!=null;
        record Read(List<Themes.Found> found,List<Themes.Row> rows,boolean listed){}
        new SwingWorker<Read,Void>(){
            @Override protected Read doInBackground(){
                List<Path> folders=themes.folders();
                Path comps=themes.components().toAbsolutePath().normalize();
                boolean listed=folders.stream().anyMatch(p->p.toAbsolutePath().normalize().equals(comps));
                List<Themes.Found> f=themes.scan(folders);
                return new Read(f,Themes.rows(c,f,installed,framework),listed);
            }
            @Override protected void done(){
                themesReading=false;
                if(generation==themesGeneration)try{
                    Read r=get();themeFound=r.found();themeRows=r.rows();componentsListed=r.listed();themesFramework=framework||!loaded;
                }catch(Exception ex){setStatus("The theme folders couldn't be read: "+cause(ex).getMessage());}
                for(ThemePages t:themePages.values()){t.fill();t.fillGet();}
                updateNav();barShown=null;updateSelectionBar();
                if(then!=null)then.run();
                if(themesAgain){themesAgain=false;Runnable next=themesPending;themesPending=null;readThemes(next);}
            }
        }.execute();
    }

    /** A theme, font set or icon set ready to install, from a source's release, a link or a file. */
    private record ThemeJob(Themes.Item item,Themes.Package pkg,Themes.Offering offering,Themes.Row row,String origin,String url,Path cleanup){}
    /** Install / Update / Replace / Update All from Available: asked once, each package downloaded (an asset once)
     *  and checked; loose font files get their families chosen first (an update keeps the families it had). */
    private void installThemeRows(List<Themes.Row> rows){
        if(busy||!loaded||rows.isEmpty())return;
        if(!themesFramework){setStatus("Themes, fonts and icons need Framework: Themes: add it first.");return;}
        boolean update=rows.stream().allMatch(r->r.kind()==Themes.Kind.UPDATE);
        boolean replace=rows.size()==1&&rows.get(0).kind()==Themes.Kind.REPLACE;
        String verb=update?"Update":replace?"Replace":"Install";
        List<String> lines=new ArrayList<>();
        for(Themes.Row r:rows)lines.add(r.offering().name()+" "+(r.kind()==Themes.Kind.UPDATE?r.status().substring("Update ".length()):Devices.shown(r.offering().version()))+" from "+r.offering().repo());
        String title=rows.size()==1?verb+" "+rows.get(0).offering().name()+"?":verb+" "+rows.size()+" themes, font sets and icon sets?";
        if(!PromptDialog.confirm(frame,title,String.join("\n",lines),THEME_NOTE,verb))return;
        List<Themes.Row> go=List.copyOf(rows);List<Themes.Found> now=themeFound;
        Map<Long,Path> fetched=new HashMap<>();
        runAsync("Downloading "+(go.size()==1?go.get(0).offering().name():go.size()+" items"),false,()->{
            List<ThemeJob> jobs=new ArrayList<>();List<String> failed=new ArrayList<>();
            for(Themes.Row r:go){
                try{jobs.add(new ThemeJob(r.offering().item(),themes.fetch(r.offering(),fetched),r.offering(),r,null,null,null));}
                catch(IOException ex){failed.add(r.offering().name()+" can't be downloaded: "+ex.getMessage());}
            }
            return new Object[]{jobs,failed};
        },x->{
            @SuppressWarnings("unchecked") List<ThemeJob> jobs=(List<ThemeJob>)x[0];
            @SuppressWarnings("unchecked") List<String> failed=(List<String>)x[1];
            installThemeJobs(jobs,failed,now,()->{for(Path f:fetched.values())try{Files.deleteIfExists(f);}catch(IOException ignored){}});
        });
    }
    private static final String THEME_NOTE="Each is checked before it goes in: colours, fonts and icons only; nothing in it runs. "
        +"Choose it in Bitwig under Settings › Appearance.";
    /** Chooses the families of loose fonts (on the event thread), then installs the jobs off it. */
    private void installThemeJobs(List<ThemeJob> jobs,List<String> failed,List<Themes.Found> now,Runnable cleanup){installThemeJobs(jobs,failed,now,cleanup,null);}
    /** As above; {@code fromNote} (a file's or link's: what was left out, no updates) goes in the font chooser's note. */
    private void installThemeJobs(List<ThemeJob> jobs,List<String> failed,List<Themes.Found> now,Runnable cleanup,String fromNote){
        Map<ThemeJob,Themes.Plan> plans=new HashMap<>();
        List<ThemeJob> go=new ArrayList<>();
        List<String> skipped=new ArrayList<>(failed);
        for(ThemeJob j:jobs){
            if(!j.item().loose()){go.add(j);continue;}
            Themes.Found had=now.stream().filter(f->f.record()!=null&&f.key().equals(j.item().key())).findFirst().orElse(null);
            if(j.row()!=null&&j.row().kind()==Themes.Kind.UPDATE&&had!=null){plans.put(j,themes.keepRoles(had.record(),j.item()));go.add(j);continue;}
            Map<String,String> guess=Themes.guessRoles(j.item().fonts());
            if(j.offering()!=null)for(var e:j.offering().extra().fonts().entrySet())
                for(String f:j.item().fonts())if(Themes.last(f).equalsIgnoreCase(e.getValue()))guess.put(e.getKey(),f);
            String[] name={j.item().name()};
            // Installing under a name Patchbay already installed replaces that set: said before it happens.
            Themes.Found same=now.stream().filter(f->f.record()!=null&&f.name().equalsIgnoreCase(j.item().name())).findFirst().orElse(null);
            String replaces=same==null?"":"\n\nA font set named "+same.name()+" is installed: installing under that name replaces it. Change the name to keep both.";
            Map<String,String> roles=PromptDialog.fontFamilies(frame,"Install "+j.item().name()+"?",
                "Patchbay sorted "+j.item().fonts().size()+(j.item().fonts().size()==1?" font file":" font files")+" into Bitwig's font families by their names, as shown below. Change any, then Install."+replaces,
                "A family left at Bitwig's own keeps Bitwig's font. Fonts are used from Bitwig's next start, once chosen under Settings › Appearance › Fonts."
                    +(fromNote==null?"":"\n"+fromNote),
                name,Themes.FAMILIES,j.item().fonts(),guess,f->Themes.describe(j.pkg().source(),f));
            if(roles==null){skipped.add("Left out "+j.item().name());continue;}
            plans.put(j,new Themes.Plan(name[0],roles));go.add(j);
        }
        if(go.isEmpty()){
            for(ThemeJob j:jobs)close(j);cleanup.run();
            setStatus(skipped.isEmpty()?"Nothing installed.":String.join(". ",skipped)+".");return;
        }
        runAsync("Installing "+(go.size()==1?go.get(0).item().name():go.size()+" items"),false,()->{
            List<String> done=new ArrayList<>(),out=new ArrayList<>(skipped);
            try{
                for(ThemeJob j:go){
                    try{
                        Themes.Found replacing=j.row()!=null&&j.row().kind()==Themes.Kind.REPLACE?now.stream().filter(f->f.record()!=null&&f.key().equals(j.item().key())).findFirst().orElse(null):null;
                        List<String> warnings=j.offering()!=null?themes.install(j.offering(),j.pkg(),plans.get(j),replacing)
                            :themes.install(j.item(),j.pkg().source(),plans.get(j),j.origin(),j.url(),"","","",null);
                        Themes.Plan p=plans.get(j);
                        done.add((p!=null&&p.name()!=null&&!p.name().isBlank()?p.name():j.item().name())+(j.offering()!=null?" "+Devices.shown(j.offering().version()):""));
                        for(String w:warnings)out.add(j.item().name()+": "+w);
                    }catch(IOException ex){out.add(j.item().name()+" can't be installed: "+ex.getMessage());}
                }
            }finally{for(ThemeJob j:jobs)close(j);cleanup.run();}
            return new Object[]{done,out};
        },x->{
            @SuppressWarnings("unchecked") List<String> done=(List<String>)x[0];
            @SuppressWarnings("unchecked") List<String> out=(List<String>)x[1];
            List<String> parts=new ArrayList<>();
            if(!done.isEmpty())parts.add("Installed "+String.join(", ",done)+"; choose in Bitwig under Settings › Appearance");
            parts.addAll(out);
            String summary=String.join(". ",parts)+".";
            setStatus(summary);readThemes(()->setStatus(summary));
        });
    }
    private static void close(ThemeJob j){
        try{j.pkg().close().close();}catch(Exception ignored){}
        if(j.cleanup()!=null)try{Files.deleteIfExists(j.cleanup());}catch(IOException ignored){}
    }
    /** Install from File… on Themes, Fonts or Icons: a ZIP, a .bte file, or font files (several at once). */
    private void chooseThemeFiles(ThemePages t){
        if(busy||!loaded)return;
        if(!themesFramework){setStatus("Themes, fonts and icons need Framework: Themes: add it first.");return;}
        List<Path> files=NativeFilePicker.openMany(frame,"install-theme","Install "+t.many+" (a ZIP, a .bte file, or font files)",null);
        if(files.isEmpty())return;
        String label=files.size()==1?files.get(0).getFileName().toString():files.size()+" files";
        runAsync("Checking "+label,false,()->Themes.open(files,null),pkg->confirmThemePackage(pkg,Themes.FILE,files.size()==1?files.get(0).toAbsolutePath().toString():files.get(0).getParent().toString(),null,label));
    }
    /** Install from Link… on Themes, Fonts or Icons. */
    private void installThemeLink(ThemePages t){
        if(busy||!loaded)return;
        if(!themesFramework){setStatus("Themes, fonts and icons need Framework: Themes: add it first.");return;}
        String pasted=askForLink("a ZIP of themes, font sets or icon sets, a .bte file, or a font file, or its page on GitHub",
            Character.toUpperCase(t.many.charAt(0))+t.many.substring(1));
        if(pasted==null)return;
        Path tmp=themes.cache.resolve("link");
        runAsync("Downloading "+pasted,false,()->{Themes.deleteTree(tmp);return themes.openLink(pasted,tmp);},
            pkg->confirmThemePackage(pkg,Themes.LINK,GitHub.fileLink(pasted),tmp,pasted));
    }
    private void confirmThemePackage(Themes.Package pkg,String origin,String url,Path cleanup,String label){
        List<String> lines=new ArrayList<>();
        for(Themes.Item it:pkg.items())lines.add(it.name()+" ("+String.join(", ",it.parts().stream().map(p->p.label.toLowerCase(Locale.ROOT)).toList())
            +(it.loose()?", from "+it.fonts().size()+" font files":"")+")");
        String note=(pkg.refused().isEmpty()?"":"Left out: "+String.join("; ",pkg.refused())+".\n")+THEME_NOTE
            +" From a "+(Themes.LINK.equals(origin)?"link":"file")+", "+(pkg.items().size()==1?"it gets":"they get")+" no updates.";
        boolean one=pkg.items().size()==1;
        // Font sets from files: the chooser asks (with the mapping, and any set it replaces), so no second question first.
        boolean fontSets=pkg.items().stream().allMatch(Themes.Item::loose);
        String fromNote=(pkg.refused().isEmpty()?"":"Left out: "+String.join("; ",pkg.refused())+". ")
            +"From a "+(Themes.LINK.equals(origin)?"link":"file")+", it gets no updates.";
        // Anything else installed under a name Patchbay already installed replaces it: said in the question.
        List<String> replacing=new ArrayList<>();
        for(Themes.Item it:pkg.items())for(Themes.Found f:themeFound)
            if(!it.loose()&&f.record()!=null&&f.name().equalsIgnoreCase(it.name()))replacing.add(f.name());
        if(!replacing.isEmpty())lines.add("\nReplaces the installed "+String.join(", ",replacing)+" of the same name.");
        if(!fontSets&&!PromptDialog.confirm(frame,one?"Install "+pkg.items().get(0).name()+"?":"Install "+pkg.items().size()+" items from "+label+"?",String.join("\n",lines),note,"Install")){
            try{pkg.close().close();}catch(Exception ignored){}
            if(cleanup!=null)try{Themes.deleteTree(cleanup);}catch(IOException ignored){}
            return;
        }
        List<ThemeJob> jobs=new ArrayList<>();
        // One package: closed once, after the last item.
        for(int i=0;i<pkg.items().size();i++){
            Themes.Package p=i==pkg.items().size()-1?pkg:new Themes.Package(pkg.items(),pkg.source(),pkg.refused(),()->{});
            jobs.add(new ThemeJob(pkg.items().get(i),p,null,null,origin,url,null));
        }
        installThemeJobs(jobs,List.of(),themeFound,()->{if(cleanup!=null)try{Themes.deleteTree(cleanup);}catch(IOException ignored){}},fontSets?fromNote:null);
    }
    private void removeTheme(ThemePages t,Themes.Found f){
        if(busy||f.record()==null)return;
        String all=t.has(f.parts()).substring(4);
        // A theme listed on Fonts or Icons for its own fonts or icons goes as a whole: said before it does.
        String whole=t.part!=Themes.Part.THEME&&f.parts().contains(Themes.Part.THEME)
            ?"\n\nThis is a theme's "+(t.part==Themes.Part.FONTS?"fonts":"icons")+": removing it removes the whole theme, not only its "+(t.part==Themes.Part.FONTS?"fonts":"icons")+".":"";
        if(!PromptDialog.confirm(frame,"Remove "+f.name()+"?","Deletes "+f.path()+(f.parts().size()>1?", with all it has: "+all:"")+"."+whole,
            (f.record().fromSource()?"Install it from Available to bring it back.":"Installing it again brings it back.")
            +" If Bitwig uses it, Bitwig keeps its own look for that part until you choose another.","Remove"))return;
        Themes.Record rec=f.record();
        runAsync("Removing "+f.name(),false,()->{themes.remove(rec);return rec;},
            x->{String s="Removed "+f.name()+".";setStatus(s);readThemes(()->setStatus(s));});
    }
    /** Devices › Install from File…: device files, or a ZIP of them, on this computer. */
    private void chooseDeviceFiles(){
        if(busy||!loaded)return;
        FolderListConfig config=DeviceFoldersTool.config(service.paths().mods);
        if(config==null){setStatus("Devices need Framework: Nitro Devices: add it first.");return;}
        List<Path> files=NativeFilePicker.openMany(frame,"install-device","Install devices (device files, or a ZIP of them)",null);
        if(files.isEmpty())return;
        runAsync("Checking "+(files.size()==1?files.get(0).getFileName().toString():files.size()+" files"),false,()->{
            List<String> names=new ArrayList<>(),failed=new ArrayList<>();
            for(Path f:files){
                try{Devices.LinkResult r=devices.installFile(f);names.addAll(r.installed());failed.addAll(r.notes());}
                catch(IOException ex){failed.add(f.getFileName()+" can't be installed: "+ex.getMessage());}
            }
            devices.prune();
            return new Object[]{names,failed};
        },x->{
            @SuppressWarnings("unchecked") List<String> names=(List<String>)x[0];
            @SuppressWarnings("unchecked") List<String> failed=(List<String>)x[1];
            List<String> parts=new ArrayList<>();
            if(!names.isEmpty())parts.add("Installed "+String.join(", ",names)+" from "+(files.size()==1?"the file":"the files")+"; used from the next Load");
            parts.addAll(failed);
            String s=String.join(". ",parts)+".";
            setStatus(s);runToolChecks(null);readDevices(()->setStatus(s));
        });
    }

    // =====================================================================================
    // Reading, and working out what blocks Load
    // =====================================================================================

    /** Reads mods, components and maps off the event thread (it hashes bitwig.jar), then shows them. */
    private void readEverything(boolean first){readEverything(first,null);}
    /** As above, then does {@code then}, if any, once the new read is shown. The settings are read
     *  again first: the command line (or another Patchbay) may have changed them. */
    private void readEverything(boolean first,Runnable then){
        long generation=++readGeneration;
        if(!first&&!busy){
            try{service.config().load();}catch(IOException ex){setStatus("The settings couldn't be read: "+ex.getMessage());}
            st.reloadDisabled();
            favourites.clear();favourites.addAll(service.config().favouriteMods());
        }
        new SwingWorker<ModsState.Read,Void>(){
            @Override protected ModsState.Read doInBackground() throws Exception {return ModsState.read(service);}
            @Override protected void done(){
                if(generation!=readGeneration)return;
                try{
                    List<String> back=st.apply(get());
                    if(!back.isEmpty())saveDisabled();
                    saveTicks();
                    boolean wasLoaded=loaded;loaded=true;
                    recompute();
                    fillMaps();
                    // Nitro Devices (and so Device Folders) may have come or gone with the mods, and Framework: Themes.
                    readDevices(null);readThemes(null);
                    if(!wasLoaded){
                        // The update check when Patchbay opens (off in Settings: the cache only), in the background.
                        fillSources();
                        refreshSources(service.config().checkOnOpen(),true);
                    }else recomputeGet(null);
                    if(page==Page.SETTINGS)fillSettings();
                    if(!wasLoaded&&!sessionRunning)setStatus(readyText());
                    if(!back.isEmpty())setStatus("Enabled "+String.join(", ",back)+" again: a ticked mod needs "+(back.size()==1?"it.":"them."));
                    // A tool problem found after an add would reset the status line: say the add's result after it.
                    runToolChecks(then);
                }catch(Exception ex){
                    Throwable t=ex.getCause()==null?ex:ex.getCause();
                    loaded=true;setStatus("Mods couldn't be read: "+t.getMessage());updateControls();
                }
            }
        }.execute();
    }

    /** Asks the tools, off the event thread, what is wrong; then does {@code then}, if any. */
    private void runToolChecks(Runnable then){
        Path mods=service.paths().mods;
        if(toolCheckRunning&&then==null)return;
        toolCheckRunning=true;
        new SwingWorker<List<BmlTools.Problem>,Void>(){
            @Override protected List<BmlTools.Problem> doInBackground(){return ModsState.toolProblems(mods);}
            @Override protected void done(){
                toolCheckRunning=false;
                try{List<BmlTools.Problem> found=get();if(!found.equals(st.toolProblems)){st.toolProblems=List.copyOf(found);recompute();}}
                catch(Exception ignored){}
                if(then!=null)then.run();
            }
        }.execute();
    }

    /** Works out every issue and what blocks Load from what was read and what is ticked, then
     *  updates every view of it. */
    private void recompute(){
        st.recompute();
        fillMods();fillErrors();updateNav();updateErrorStrip();updateControls();updateSelectionBar();
        if(loaded&&!busy&&!sessionRunning&&!launchCheckRunning)setStatus(heldStatus!=null&&System.currentTimeMillis()<heldUntil?heldStatus:readyText());
    }
    private String readyText(){
        int n=modEntries().size();
        String mods=n+(n==1?" mod":" mods");
        if(!st.blockers.isEmpty())return st.blockers.size()+(st.blockers.size()==1?" error blocks":" errors block")+" Load · "+mods;
        return "Ready · "+mods;
    }

    // =====================================================================================
    // Maps
    // =====================================================================================
    private JComponent buildMapsPage(){
        // The page's job: mods run on the installed Bitwig. Outside Debug Mode it is a status page: whether this Bitwig
        // is supported, by which map, and what to do next, with the buttons in the toolbar; maps installed for other
        // Bitwig versions show under it only when there are any, to remove. Debug Mode shows the compact page: the
        // status card with its buttons, and the maps release's full list, for authors testing other versions.
        getMap.addActionListener(e->checkReleases(false));
        importMap.addActionListener(e->importMap());
        openMaps.addActionListener(e->openFolder(service.paths().root.resolve("maps")));
        debugMode.addActionListener(e->{if(loaded)fillMaps();if(page==Page.SETTINGS)fillSettings();});
        mapsTable.setDefaultRenderer(Object.class,new Cell((c,row,col)->styleMap(c,mapsModel.get(row),col)));
        mapsTable.columns("maps",ListTable.FIT,ListTable.FIT,ListTable.FILL,ListTable.FIT,ListTable.FIT);
        mapsTable.getSelectionModel().addListSelectionListener(e->{if(!e.getValueIsAdjusting())updateSelectionBar();});
        mapsStatus.setBackground(WELL);
        JPanel debugPage=new JPanel(new BorderLayout());debugPage.setBackground(WELL);
        debugPage.add(mapsStatus,BorderLayout.NORTH);
        mapsList.setBackground(WELL);mapsList.add(scroll(mapsTable,WELL),"list");
        debugPage.add(mapsList,BorderLayout.CENTER);
        JTextArea note=wrapping(AppText.MAPS_NOTE,ui(13),MUTED);
        JPanel noteBox=new JPanel(new BorderLayout());noteBox.setBackground(WELL);noteBox.setBorder(new EmptyBorder(10,14,12,14));noteBox.add(note);
        debugPage.add(noteBox,BorderLayout.SOUTH);
        JPanel statusPage=new JPanel(new BorderLayout());statusPage.setBackground(WELL);
        statusPage.add(mapsPage,BorderLayout.CENTER);
        mapsOthers.setBackground(WELL);mapsOthers.setLayout(new BoxLayout(mapsOthers,BoxLayout.Y_AXIS));
        statusPage.add(mapsOthers,BorderLayout.SOUTH);
        mapsBody.setBackground(WELL);mapsBody.add(statusPage,"status");mapsBody.add(debugPage,"debug");
        mapsBar.setOpaque(false);
        return page("Maps",mapsMeta,mapsBar,mapsBody);
    }
    private boolean mapsDebug(){return debugMode.isVisible()&&debugMode.isSelected();}
    private void styleMap(Cell c,MapPacks.Pack p,int col){
        MapPacks.Pack inUse=st.maps.inUse();
        if(p.directory()==null){
            PatchbayReleases.MapAsset a=releaseInfo.map(p.targetKey());
            switch(col){
                case 0->{c.a="Bitwig "+p.bitwig();c.ca=MUTED;}
                case 1->{c.a=osName(p);c.ca=MUTED;c.fa=ui(13);}
                case 2->{c.a=a==null||a.size()<=0?"":megabytes(a.size());c.ca=MUTED;c.fa=ui(13);}
                case 3->{c.a="Available";c.ca=TEXT;c.fa=ui(13);}
                case 4->{c.a=p.version();c.ca=MUTED;c.fa=ui(13);}
                default->{}
            }
            return;
        }
        if(p.problem()!=null){
            if(col==0){c.a=p.id();c.ca=TEXT;}
            if(col==2){c.a="Can't be used: "+p.problem();c.ca=FAULT;c.fa=ui(13);}
            return;
        }
        switch(col){
            case 0->{c.a="Bitwig "+p.bitwig();}
            case 1->{c.a=osName(p);c.ca=MUTED;c.fa=ui(13);}
            case 3->{if(p==inUse){c.a="In use";c.ca=ACCENT;c.fa=ui(13);}
                     else if(newerMap(p)!=null){c.a="Update available";c.ca=TEXT;c.fa=ui(13);}
                     if(p==inUse&&newerMap(p)!=null)c.b="  ·  update available";}
            case 4->{c.a=p.version();c.ca=MUTED;c.fa=ui(13);}
            default->{}
        }
    }
    /** The OS column: the platform's name alone ("Windows"), for installed maps as for those on GitHub, whose
     *  release can't say the architecture. */
    private static String osName(MapPacks.Pack p){
        String k=p.targetKey()==null?"":p.targetKey();
        return k.contains("-")?RemapCheck.platformName(k.substring(0,k.indexOf('-'))):p.platform();
    }
    /** Debug Mode's list: the maps release's packs for this platform (every Bitwig version) that aren't installed, as rows. */
    private List<MapPacks.Pack> availableMaps(){
        Set<String> have=new HashSet<>();
        for(MapPacks.Pack p:st.maps.packs())if(p.problem()==null)have.add(p.targetKey());
        List<MapPacks.Pack> out=new ArrayList<>();
        for(PatchbayReleases.MapAsset a:releaseInfo.maps())
            if(a.platform().equals(UnsupportedBitwig.platform())&&!have.contains(a.key()))
                out.add(new MapPacks.Pack(a.name(),a.version(),"",a.bitwig(),RemapCheck.platformName(a.platform()),"",Map.of(),a.key(),null,null));
        out.sort((x,y)->MapPacks.compareVersions(y.bitwig(),x.bitwig()));
        return out;
    }
    /** The maps release's newer pack for an installed one, or null. */
    private PatchbayReleases.MapAsset newerMap(MapPacks.Pack p){
        if(p.directory()==null||p.problem()!=null)return null;
        PatchbayReleases.MapAsset a=releaseInfo.map(p.targetKey());
        try{return a!=null&&Sources.newer(a.version(),p.version())?a:null;}catch(RuntimeException ex){return null;}
    }
    /** The installed Bitwig's map on the maps release when it has none installed, or null. */
    private PatchbayReleases.MapAsset missingMap(){
        if(st.maps.inUse()!=null||st.maps.installedVersion()==null)return null;
        return releaseInfo.map(UnsupportedBitwig.platform()+"-"+st.maps.installedVersion());
    }
    /** The sidebar's dot: the installed Bitwig's map is missing, or has an update. */
    private Color mapsDot(){
        if(st.maps.installedSha()==null)return null;
        MapPacks.Pack inUse=st.maps.inUse();
        if(inUse==null)return FAULT;
        return newerMap(inUse)!=null?ACCENT:null;
    }
    private static String megabytes(long bytes){return Math.max(1,Math.round(bytes/1_000_000.0))+" MB";}
    private void fillMaps(){
        boolean debug=mapsDebug();
        MapPacks.Pack keep=selectedMap();
        MapPacks.Pack inUse=st.maps.inUse();
        List<MapPacks.Pack> rows=new ArrayList<>(st.maps.packs());
        if(debug)rows.addAll(availableMaps());
        mapsModel.set(rows);
        if(keep!=null)for(int i=0;i<rows.size();i++)if(rows.get(i).id().equals(keep.id())&&Objects.equals(rows.get(i).directory(),keep.directory())){reselect(mapsTable,i);break;}
        mapsCards.show(mapsList,"list");
        mapsBodyCards.show(mapsBody,debug?"debug":"status");
        if(!debug)mapsTable.clearSelection();
        int others=(int)st.maps.packs().stream().filter(p->p!=inUse).count();
        mapsMeta.setText(debug?st.maps.packs().size()+" installed · "+(rows.size()-st.maps.packs().size())+" more on GitHub"
            :inUse!=null?"map "+inUse.version()+(others==0?"":" · "+others+(others==1?" other map":" other maps")+" installed"):"");

        // The news, said twice: as Debug Mode's card (a dot, a headline and a paragraph) and as the status page.
        Color dot;String head,detail;FlatButton action=null,pageAction=null;
        String v=inUse!=null?inUse.bitwig():st.maps.installedVersion();
        String checked=releaseInfo.checked()<=0?"Not yet":checkedWhen(releaseInfo.checked());
        String yours=(v==null?"Unknown":v)+" · "+RemapCheck.platformName(UnsupportedBitwig.platform());
        if(inUse!=null){
            dot=ACCENT;head="Bitwig Studio "+v+" is supported";
            detail=AppText.MAP_PROVIDES+". Map version "+inUse.version()+".";
            mapsPage.set(PageIcons.MAPS,false,head,AppText.MAP_PROVIDES.replace(". ",".\n")).facts("Map version",inUse.version(),"Last checked",checked);
            PatchbayReleases.MapAsset newer=newerMap(inUse);
            if(newer!=null){detail+=" Map version "+newer.version()+" is on GitHub.";
                action=new FlatButton("Update Map ("+megabytes(newer.size())+")");action.addActionListener(x->importFromGitHub(newer));
                pageAction=new FlatButton("Update Map to "+newer.version()+" ("+megabytes(newer.size())+")",Kind.PRIMARY);
                pageAction.addActionListener(x->importFromGitHub(newer));}
        }else if(st.maps.installedSha()==null){
            dot=DIM;head="Bitwig Studio not found";detail="Choose Bitwig Studio in Settings.";
            mapsPage.set(PageIcons.MAPS_CUT,false,head,detail);
        }else if(v==null||UnsupportedBitwig.modified(v,st.maps.packs())){
            UnsupportedBitwig.Text t=UnsupportedBitwig.text(v,UnsupportedBitwig.platform(),st.maps.packs(),st.maps.installedJar());
            dot=FAULT;head=t.head();detail=t.detail();
            mapsPage.set(PageIcons.MAPS_CUT,true,head,detail).facts("Your Bitwig",yours,"Maps published",mapsPublished(),"Last checked",checked);
        }else{
            PatchbayReleases.MapAsset wanted=missingMap();
            dot=FAULT;
            if(wanted!=null){
                head="Bitwig Studio "+v+" needs its map";
                detail="Mods can't load until it's installed. Get Map downloads it from GitHub ("+megabytes(wanted.size())+").";
                action=new FlatButton("Get Map ("+megabytes(wanted.size())+")");action.addActionListener(x->importFromGitHub(wanted));
                pageAction=new FlatButton("Get Map ("+megabytes(wanted.size())+")",Kind.PRIMARY);pageAction.addActionListener(x->importFromGitHub(wanted));
            }else if(releaseInfo.checked()==0){
                head="Bitwig Studio "+v+" needs its map";
                detail="Mods can't load until it's installed. Patchbay hasn't checked GitHub for it yet.";
                pageAction=new FlatButton("Check Now",Kind.PRIMARY);pageAction.addActionListener(x->getMap.doClick());
            }else{
                head="Bitwig Studio "+v+" isn't supported yet";
                detail="No map has been published for it yet, so mods can't load on it until one is. Patchbay checks for it each time it opens.";
                action=new FlatButton("Open Maps Release");action.addActionListener(x->openLink(AppText.MAPS));
                pageAction=new FlatButton("Check Now",Kind.PRIMARY);pageAction.addActionListener(x->getMap.doClick());
            }
            mapsPage.set(PageIcons.MAPS_CUT,true,head,detail).facts("Your Bitwig",yours,"Maps published",mapsPublished(),"Last checked",checked);
        }
        if(action!=null)action.setEnabled(!mapDownloading||action.getText().equals("Open Maps Release"));
        // The page's own button does what the toolbar's does (kept there too, as in Debug Mode).
        if(pageAction!=null)pageAction.setEnabled(pageAction.getText().startsWith("Check")?getMap.isEnabled():!mapDownloading);
        mapsPage.button(pageAction);
        List<Component> buttons=new ArrayList<>();
        if(action!=null)buttons.add(action);
        buttons.add(getMap);buttons.add(importMap);
        if(debug)buttons.add(openMaps);
        // The buttons sit in Debug Mode's card, or in the toolbar above the status page.
        mapsBar.removeAll();
        if(mapsBar.getParent()!=null)mapsBar.getParent().setVisible(!debug);
        mapsStatus.removeAll();
        if(debug){
            JPanel card=new JPanel(new BorderLayout(14,0));card.setBackground(FRAME);
            card.setBorder(new CompoundBorder(new MatteBorder(0,0,1,0,SHADOW),new EmptyBorder(14,14,14,14)));
            JLabel h=label(head,semibold(15),TEXT);h.setIcon(new DotIcon(dot,9));h.setIconTextGap(10);
            JPanel text=new JPanel(new BorderLayout(0,3));text.setOpaque(false);
            text.add(h,BorderLayout.NORTH);
            JTextArea d=wrapping(detail,ui(13),MUTED);d.setBorder(new EmptyBorder(0,19,0,0));text.add(d,BorderLayout.CENTER);
            card.add(text,BorderLayout.CENTER);
            JPanel right=new JPanel(new GridBagLayout());right.setOpaque(false);right.add(row(buttons.toArray(new Component[0])));
            card.add(right,BorderLayout.EAST);
            mapsStatus.add(card);
        }else{
            List<Component> bar=new ArrayList<>();bar.add(null);bar.addAll(buttons);
            mapsBar.add(row(bar.toArray(new Component[0])));
        }
        mapsBar.revalidate();mapsBar.repaint();
        mapsStatus.revalidate();mapsStatus.repaint();

        // Maps installed for other Bitwig versions (one left behind by a Bitwig update, say), under the status page:
        // only when there are any. Debug Mode's list has them already.
        mapsOthers.removeAll();
        List<MapPacks.Pack> rest=st.maps.packs().stream().filter(p->p!=inUse).toList();
        if(!debug&&!rest.isEmpty()){
            mapsOthers.setBorder(new MatteBorder(1,0,0,0,LINE));
            JLabel title=label("OTHER MAPS INSTALLED",caps(11),DIM);title.setBorder(new EmptyBorder(14,14,6,14));
            mapsOthers.add(left(title));
            for(MapPacks.Pack p:rest){
                JPanel line=new JPanel(new BorderLayout(12,0)){
                    @Override public Dimension getMaximumSize(){return new Dimension(Integer.MAX_VALUE,getPreferredSize().height);}
                };
                line.setBackground(WELL);line.setBorder(new CompoundBorder(new MatteBorder(0,0,1,0,LINE),new EmptyBorder(6,14,6,14)));
                String what=p.problem()!=null?p.id()+" · can't be used: "+p.problem()
                    :"Bitwig "+p.bitwig()+" · "+osName(p)+" · map "+p.version()+" · not used by the Bitwig you have";
                line.add(label(what,ui(13),p.problem()!=null?FAULT:MUTED),BorderLayout.CENTER);
                FlatButton remove=new FlatButton("Remove");remove.addActionListener(x->removeMap(p));
                line.add(remove,BorderLayout.EAST);
                mapsOthers.add(left(line));
            }
        }else mapsOthers.setBorder(null);
        mapsOthers.revalidate();mapsOthers.repaint();
        updateNav();
    }
    /** When the maps release was last checked: "Today, 09:35", or the date. */
    private static String checkedWhen(long millis){
        java.time.Instant at=java.time.Instant.ofEpochMilli(millis);
        java.time.LocalDate day=at.atZone(ZoneId.systemDefault()).toLocalDate();
        return day.equals(java.time.LocalDate.now())?"Today, "+DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault()).format(at):CHECK_TIME.format(at);
    }
    /** The maps published for this platform: "9 versions, 6.0 to 6.1.10". */
    private String mapsPublished(){
        List<String> v=new ArrayList<>();
        for(PatchbayReleases.MapAsset a:releaseInfo.maps())if(a.platform().equals(UnsupportedBitwig.platform())&&!v.contains(a.bitwig()))v.add(a.bitwig());
        if(v.isEmpty())return releaseInfo.checked()>0?"None yet":"Not checked yet";
        v.sort(MapPacks::compareVersions);
        return v.size()==1?v.get(0):v.size()+" versions, "+v.get(0)+" to "+v.get(v.size()-1);
    }
    /** Deletes an installed map's folder, after asking: it can be got again from GitHub or Import Map…. */
    private void removeMap(MapPacks.Pack p){
        Path maps=service.paths().root.resolve("maps").toAbsolutePath().normalize();
        Path dir=p.directory()==null?null:p.directory().toAbsolutePath().normalize();
        if(dir==null||!dir.startsWith(maps)||dir.equals(maps)||Files.isSymbolicLink(dir))return;
        String name=p.problem()!=null?p.id():"the map for Bitwig "+p.bitwig()+" ("+osName(p)+")";
        if(!PromptDialog.confirm(frame,"Remove "+name+"?","Its folder in maps is deleted. If you need it again, get it from GitHub or with Import Map….",null,"Remove"))return;
        try{ModInstaller.deleteTree(dir);setStatus("Removed "+name+".");}
        catch(IOException ex){setStatus("The map couldn't be removed: "+ex.getMessage());}
        String done="Removed "+name+".";
        readEverything(false,()->setStatus(done));
    }
    private MapPacks.Pack selectedMap(){int r=mapsTable.getSelectedRow();return r<0||r>=mapsModel.items.size()?null:mapsModel.get(r);}
    /** Downloads a map from the maps release (checked against GitHub's checksum) and installs it with Import Map's own importer. */
    private void importFromGitHub(PatchbayReleases.MapAsset a){
        if(mapDownloading)return;
        mapDownloading=true;importMap.setEnabled(false);fillMaps();updateSelectionBar();
        String what="the map for Bitwig "+a.bitwig();
        setStatus("Downloading "+what+"…");
        new SwingWorker<String,Long>(){
            @Override protected String doInBackground() throws Exception {
                Path zip=releases.download(a,this::publish);
                try{return MapPackImporter.importZip(zip,service.paths().root);}
                finally{Files.deleteIfExists(zip);}
            }
            @Override protected void process(List<Long> chunks){
                long got=chunks.get(chunks.size()-1);
                setStatus("Downloading "+what+(a.size()>0?" · "+Math.min(100,got*100/a.size())+"%":"")+"…");
            }
            @Override protected void done(){
                mapDownloading=false;importMap.setEnabled(true);
                try{String done=get()+"; used from the next Load.";setStatus(done);readEverything(false,()->setStatus(done));}
                catch(Exception ex){
                    Throwable t=cause(ex);
                    setStatus(t instanceof GitHub.Mismatch?"The map wasn't installed: the download doesn't match GitHub's checksum."
                        :"The map couldn't be imported: "+t.getMessage());
                    fillMaps();updateSelectionBar();
                }
            }
        }.execute();
    }
    private void importMap(){
        Path file=NativeFilePicker.open(frame,"map","Import a "+AppText.NAME+" map ZIP","zip",null);
        if(file==null)return;
        importMap.setEnabled(false);
        new SwingWorker<String,Void>(){
            @Override protected String doInBackground() throws Exception {return MapPackImporter.importZip(file,service.paths().root);}
            @Override protected void done(){
                importMap.setEnabled(true);
                try{String done=get()+"; used from the next Load.";setStatus(done);readEverything(false,()->setStatus(done));}
                catch(Exception ex){setStatus("The map couldn't be imported: "+cause(ex).getMessage());}
            }
        }.execute();
    }

    // =====================================================================================
    // Errors
    // =====================================================================================
    private JComponent buildErrorsPage(){
        errorsTable.setDefaultRenderer(Object.class,new Cell((c,row,col)->styleIssue(c,errorsModel.get(row),col)));
        errorsTable.columns("errors",ListTable.FIT,ListTable.FIT,-55,-45);
        errorsTable.getSelectionModel().addListSelectionListener(e->{if(!e.getValueIsAdjusting())updateSelectionBar();});
        // A click on the row already selected shows its whole text below, or closes it again, as a click on the detail does.
        errorsTable.addMouseListener(new MouseAdapter(){
            private int was=-1;
            @Override public void mousePressed(MouseEvent e){was=errorsTable.getSelectedRow();}
            @Override public void mouseClicked(MouseEvent e){
                if(SwingUtilities.isLeftMouseButton(e)&&e.getClickCount()==1&&was>=0&&errorsTable.rowAtPoint(e.getPoint())==was)toggleBar(!barExpanded);
            }
        });
        errorsContent.setBackground(WELL);
        errorsContent.add(scroll(errorsTable,WELL),"list");
        errorsContent.add(empty(PageIcons.ERRORS_CLEAR,"No installation issues","Installed mods and settings have nothing to fix."),"empty");
        return page("Errors",errorsMeta,null,errorsContent);
    }
    /** An issue's background and edge: red for what blocks Load, yellow for a warning, the accent for information. */
    private static Color[] severityLook(PackageInventory.Issue i){
        return switch(i.severity()){
            case BLOCKING->new Color[]{FAULT_BG,FAULT};
            case WARNING->new Color[]{CAUTION_BG,CAUTION};
            case INFO->new Color[]{ACCENT_SEL,ACCENT};
        };
    }
    private static String severity(PackageInventory.Issue i){
        return switch(i.severity()){case BLOCKING->"Blocking";case WARNING->"Warning";case INFO->"Info";};
    }
    private void styleIssue(Cell c,PackageInventory.Issue i,int col){
        switch(col){
            case 0->{c.a=severity(i);c.ca=switch(i.severity()){case BLOCKING->FAULT;case WARNING->CAUTION;case INFO->DIM;};c.fa=semibold(13);}
            case 1->{c.a=packageName(i);c.ca=TEXT;c.fa=ui(13);}
            case 2->{c.a=i.message();c.ca=i.severity()==PackageInventory.Severity.INFO?MUTED:TEXT;c.fa=ui(13);}
            case 3->{c.a=i.remedy();c.ca=MUTED;c.fa=ui(13);}
            default->{}
        }
    }
    private String packageName(PackageInventory.Issue i){
        if("BITWIG_NOT_FOUND".equals(i.code()))return "Bitwig Studio";
        if("LOOK_PROBLEM".equals(i.code()))return service.config().matchTheme()?"Match my Bitwig theme":"Look";
        for(PackageInventory.Entry e:modEntries())if(e.directory.equals(i.packagePath())&&e.id!=null)return e.name;
        Path f=i.packagePath().getFileName();return f==null?i.packagePath().toString():f.toString();
    }
    private void fillErrors(){
        PackageInventory.Issue keep=selectedIssue();
        errorsModel.set(st.allIssues);
        long blocking=st.allIssues.stream().filter(PackageInventory.Issue::blocking).count();
        long info=st.allIssues.stream().filter(i->i.severity()==PackageInventory.Severity.INFO).count();
        long warnings=st.allIssues.size()-blocking-info;
        errorsMeta.setText(st.allIssues.isEmpty()?"":blocking+" blocking · "+warnings+(warnings==1?" warning":" warnings")+" · "+info+" info");
        errorsCards.show(errorsContent,st.allIssues.isEmpty()?"empty":"list");
        reselect(errorsTable,keep==null?-1:st.allIssues.indexOf(keep));
    }
    private PackageInventory.Issue selectedIssue(){int r=errorsTable.getSelectedRow();return r<0||r>=errorsModel.items.size()?null:errorsModel.get(r);}
    private void showIssue(PackageInventory.Issue issue){
        activate(Page.ERRORS);
        int row=st.allIssues.indexOf(issue);
        reselect(errorsTable,row);
        errorsTable.requestFocusInWindow();
    }
    /** Where an issue's Open Location goes: the package's folder (a loose file's folder), the
     *  session folder; only inside Patchbay's own mods and sessions folders, never through a link. */
    private Path issueLocation(PackageInventory.Issue issue){
        String code=issue.code();
        if("BITWIG_NOT_FOUND".equals(code))return null;
        Path p=issue.packagePath();
        if(Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS))p=p.getParent();
        return safeLocation(p)?p:null;
    }
    private boolean safeLocation(Path path){
        if(path==null)return false;
        Path n=path.toAbsolutePath().normalize();
        Path rootPath=service.paths().root.toAbsolutePath().normalize();
        List<Path> roots=List.of(service.paths().mods.toAbsolutePath().normalize(),service.paths().sessionsDir.toAbsolutePath().normalize());
        Path base=roots.stream().filter(n::startsWith).findFirst().orElse(null);
        if(base==null||!Files.isDirectory(n,LinkOption.NOFOLLOW_LINKS))return false;
        for(Path p=n;p!=null&&p.startsWith(rootPath);p=p.getParent()){
            if(Files.isSymbolicLink(p))return false;
            try{if(Files.readAttributes(p,java.nio.file.attribute.BasicFileAttributes.class,LinkOption.NOFOLLOW_LINKS).isOther())return false;}
            catch(IOException ex){return false;}
        }
        try{return n.toRealPath().startsWith(base.toRealPath());}catch(IOException ex){return false;}
    }

    // =====================================================================================
    // Sessions
    // =====================================================================================
    private JComponent buildSessionsPage(){
        sessionsTable.setDefaultRenderer(Object.class,new Cell((c,row,col)->styleSession(c,sessionsModel.get(row),col)));
        sessionsTable.columns("sessions",36,ListTable.FILL,ListTable.FIT,ListTable.FIT,ListTable.FIT);
        sessionsTable.getSelectionModel().addListSelectionListener(e->{
            if(e.getValueIsAdjusting())return;
            int r=sessionsTable.getSelectedRow();
            selectedSession=r<0?null:sessionsModel.get(r).id;
            updateSelectionBar();
        });
        clearAll.addActionListener(e->clearAllSessions());
        cleanupNotice.setBackground(FRAME);cleanupNotice.setVisible(false);
        JPanel list=new JPanel(new BorderLayout());list.setBackground(WELL);
        list.add(cleanupNotice,BorderLayout.NORTH);list.add(scroll(sessionsTable,WELL),BorderLayout.CENTER);
        sessionsContent.setBackground(WELL);
        sessionsContent.add(list,"list");
        sessionsContent.add(empty(PageIcons.SESSIONS,"No sessions yet","A session is kept each time "+AppText.NAME+" starts Bitwig."),"empty");
        sessionsPoll=new javax.swing.Timer(1200,e->{if(page==Page.SESSIONS&&frame.isShowing())readSessions();});
        sessionsPoll.start();
        return page("Sessions",sessionsMeta,row(null,clearAll),sessionsContent);
    }
    private static boolean active(SessionArchive a){return !a.terminal();}
    private static String sessionStatus(SessionArchive a){
        if(active(a))return "Active";
        return switch(a.state()){case "Complete"->"Complete";case "Failed"->"Failed";default->"Incomplete";};
    }
    private void styleSession(Cell c,SessionArchive a,int col){
        String st=sessionStatus(a);
        switch(col){
            case 0->c.dot=active(a)?ACCENT:"Complete".equals(st)?DIM:FAULT;
            case 1->{c.a=SESSION_DATE.format(a.created);c.ca=TEXT;}
            case 2->{c.a=st;c.ca="Complete".equals(st)||active(a)?MUTED:FAULT;c.fa=ui(13);}
            case 3->{c.a=a.debug?"Debug":"Normal";c.ca=MUTED;c.fa=ui(13);}
            case 4->{c.a=a.modIds.isBlank()?"0":String.valueOf(a.modIds.split(",").length);c.ca=MUTED;c.fa=ui(13);}
            default->{}
        }
    }
    private record SessionsRead(List<SessionArchive> sessions,int exports,long[] old){}
    private void readSessions(){
        if(sessionsReading)return;
        sessionsReading=true;
        Path reminder=service.paths().stateDir.resolve("sessions-cleanup-reminder.properties");
        new SwingWorker<SessionsRead,Void>(){
            @Override protected SessionsRead doInBackground() throws Exception {
                List<SessionArchive> all=service.archivedSessions();
                long count=0,bytes=0;
                if(!remindedRecently(reminder))for(SessionArchive a:all)if(eligibleOld(a)){count++;bytes+=folderSize(a.folder());}
                return new SessionsRead(all,service.archivedExportCount(),new long[]{count,bytes});
            }
            @Override protected void done(){
                sessionsReading=false;
                try{
                    SessionsRead r=get();
                    String keep=selectedSession;
                    sessionsModel.set(r.sessions());exportCount=r.exports();
                    reselect(sessionsTable,keep==null?-1:indexOf(r.sessions(),a->a.id.equals(keep)));
                    if(keep!=null&&sessionsTable.getSelectedRow()<0)selectedSession=null;
                    sessionsMeta.setText(r.sessions().size()+(r.sessions().size()==1?" session":" sessions"));
                    sessionsCards.show(sessionsContent,r.sessions().isEmpty()?"empty":"list");
                    clearAll.setEnabled(exportCount>0||r.sessions().stream().anyMatch(a->a.terminal()&&!a.processConfirmedAlive()));
                    fillCleanupNotice(r.old()[0],r.old()[1],reminder);
                    updateNav();updateSelectionBar();
                }catch(Exception ex){setStatus("Sessions couldn't be read: "+cause(ex).getMessage());}
            }
        }.execute();
    }
    /** The clean-up offer at the top of Sessions: completed sessions older than 7 days, unless
     *  "Keep for Now" was chosen in the last 7 days. */
    private void fillCleanupNotice(long count,long bytes,Path reminder){
        cleanupNotice.removeAll();
        if(count==0){cleanupNotice.setVisible(false);return;}
        cleanupNotice.setBorder(new CompoundBorder(new MatteBorder(0,0,1,0,SHADOW),new EmptyBorder(7,14,7,14)));
        FlatButton clear=new FlatButton("Clear Old Sessions"),keep=new FlatButton("Keep for Now");
        clear.addActionListener(e->clearOldSessions());
        keep.addActionListener(e->{markReminded(reminder);cleanupNotice.setVisible(false);});
        String text=count+(count==1?" session":" sessions")+" finished more than 7 days ago ("+sizeText(bytes)+").";
        cleanupNotice.add(row(label(text,ui(13),MUTED),null,clear,keep));
        cleanupNotice.setVisible(true);cleanupNotice.revalidate();cleanupNotice.repaint();
    }
    private SessionArchive selectedSessionArchive(){
        int r=sessionsTable.getSelectedRow();return r<0||r>=sessionsModel.items.size()?null:sessionsModel.get(r);
    }
    private static String ran(SessionArchive a){
        Duration d=a.ran();
        if(d==null)return active(a)?"running":"run time not recorded";
        long ms=d.toMillis();
        if(ms<60_000)return String.format(Locale.ROOT,"ran %.1f s",ms/1000.0);
        long min=ms/60_000;
        if(min<60)return "ran "+min+" min";
        return "ran "+min/60+" h "+min%60+" min";
    }
    private void viewLog(SessionArchive a){
        boolean live=active(a)&&a.processConfirmedAlive();
        reader.showLog(SESSION_DATE.format(a.created),"Session log"+(live?" · live":"")+" · "+a.id,a.folder(),live);
        rootCards.show(root,"reader");
    }
    private void zipSession(SessionArchive a){
        if(!a.terminal()||a.processConfirmedAlive())return;
        runAsync("Making the session's ZIP",false,()->{
            Path zip=service.zipArchivedSession(a.id);
            try{service.platform().openFolder(zip.getParent());}catch(Exception ignored){}
            return zip;
        },zip->setStatus("Session ZIP made: "+zip.getFileName()));
    }
    private void deleteSession(SessionArchive a){
        if(!a.terminal()||a.processConfirmedAlive())return;
        if(!PromptDialog.confirm(frame,"Delete this session?",
            "The session from "+SESSION_DATE.format(a.created)+" will be permanently deleted, with its log and diagnostics.",
            "Session ZIPs you made are kept.","Delete Session"))return;
        runAsync("Deleting the session",true,()->{service.deleteArchivedSession(a.id);return null;},x->{
            selectedSession=null;setStatus("Session deleted.");readSessions();
        });
    }
    private void clearAllSessions(){
        long closed=sessionsModel.items.stream().filter(a->a.terminal()&&!a.processConfirmedAlive()).count();
        if(closed==0&&exportCount==0){setStatus("No closed sessions or session ZIPs to clear.");return;}
        if(!PromptDialog.confirm(frame,"Clear all sessions?",
            counted(closed,"closed session","closed sessions",exportCount,"session ZIP","session ZIPs")+" will be permanently deleted.",
            "Active sessions and unrelated files are kept."+(exportCount>0?" Deleted ZIPs can't be recovered.":""),"Clear All"))return;
        runAsync("Clearing sessions",true,service::clearAllArchivedSessionsAndExports,r->{
            readSessions();
            String deleted=counted(r.sessionsDeleted(),"session","sessions",r.exportsDeleted(),"ZIP","ZIPs");
            setStatus((deleted.isEmpty()?"Nothing deleted":"Deleted "+deleted)+(r.failures().isEmpty()?".":"; "+r.failures().size()+" couldn't be deleted."));
            if(!r.failures().isEmpty())PromptDialog.inform(frame,"Some items couldn't be deleted",String.join("\n",r.failures()));
        });
    }
    private void clearOldSessions(){
        runAsync("Clearing old sessions",true,()->{
            int deleted=0;List<String> failures=new ArrayList<>();
            for(SessionArchive a:service.archivedSessions())if(eligibleOld(a)){
                try{service.deleteArchivedSession(a.id);deleted++;}catch(IOException ex){failures.add(a.id+": "+ex.getMessage());}
            }
            return new AbstractMap.SimpleEntry<>(deleted,failures);
        },r->{
            readSessions();
            setStatus("Deleted "+r.getKey()+(r.getKey()==1?" old session":" old sessions")+(r.getValue().isEmpty()?".":"; "+r.getValue().size()+" couldn't be deleted."));
            if(!r.getValue().isEmpty())PromptDialog.inform(frame,"Some sessions couldn't be deleted",String.join("\n",r.getValue()));
        });
    }
    private static boolean eligibleOld(SessionArchive a){
        return "Complete".equals(a.state())&&a.ended()!=null&&a.ended().isBefore(Instant.now().minus(Duration.ofDays(7)))&&!a.processConfirmedAlive();
    }
    private static boolean remindedRecently(Path state) throws IOException {
        if(!Files.exists(state,LinkOption.NOFOLLOW_LINKS))return false;
        if(Files.isSymbolicLink(state))return true;
        Properties saved=new Properties();try(var in=Files.newInputStream(state)){saved.load(in);}
        try{return !Instant.parse(saved.getProperty("last_shown_utc","")).isBefore(Instant.now().minus(Duration.ofDays(7)));}
        catch(Exception unreadable){return false;}
    }
    private static void markReminded(Path state){
        try{
            Properties p=new Properties();p.setProperty("last_shown_utc",Instant.now().toString());
            Files.createDirectories(state.getParent());
            Path temp=Files.createTempFile(state.getParent(),".cleanup-",".tmp");
            try(var out=Files.newOutputStream(temp)){p.store(out,AppText.NAME+" session clean-up: Keep for Now");}
            try{Files.move(temp,state,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);}
            catch(AtomicMoveNotSupportedException ex){Files.move(temp,state,StandardCopyOption.REPLACE_EXISTING);}
        }catch(IOException ignored){}
    }
    private static long folderSize(Path folder){
        try(var files=Files.walk(folder)){
            return files.filter(f->Files.isRegularFile(f,LinkOption.NOFOLLOW_LINKS)).mapToLong(f->{try{return Files.size(f);}catch(IOException gone){return 0;}}).sum();
        }catch(IOException|java.io.UncheckedIOException unreadable){return 0;}
    }
    private static String sizeText(long bytes){
        if(bytes<1024*1024)return Math.max(1,Math.round(bytes/1024.0))+" KB";
        double mb=bytes/(1024.0*1024.0);
        if(mb<1024)return (mb<10?String.format(Locale.ROOT,"%.1f",mb):String.valueOf(Math.round(mb)))+" MB";
        return String.format(Locale.ROOT,"%.1f GB",mb/1024);
    }
    private static String counted(long first,String one,String many,long second,String secondOne,String secondMany){
        List<String> parts=new ArrayList<>();
        if(first>0)parts.add(first+" "+(first==1?one:many));
        if(second>0)parts.add(second+" "+(second==1?secondOne:secondMany));
        return String.join(" and ",parts);
    }

    // =====================================================================================
    // Settings
    // =====================================================================================
    private JComponent buildSettingsPage(){
        settingsContent.setLayout(new BorderLayout());
        settingsContent.setBackground(WELL);
        showDebug.setSelected(!service.config().hideDebugMode());
        showDebug.addActionListener(e->changeShowDebug());
        JPanel holder=new JPanel(new BorderLayout()){
            @Override public Dimension getPreferredSize(){
                Dimension d=super.getPreferredSize();
                return new Dimension(getParent()==null?d.width:getParent().getWidth(),d.height);
            }
        };
        holder.setBackground(WELL);holder.add(settingsContent,BorderLayout.NORTH);
        JScrollPane s=scroll(holder,WELL);
        s.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        return page("Settings",null,null,s);
    }
    /**
     * The Settings page: About first, then the groups (Bitwig Studio, Appearance, Sources, Device folders, Updates,
     * Troubleshooting) in one centred column; every change applies at once.
     */
    private void fillSettings(){
        String focus=SettingsRows.focusKey(settingsContent);
        JViewport view=(JViewport)SwingUtilities.getAncestorOfClass(JViewport.class,settingsContent);
        Point at=view==null||settingsOpening?new Point(0,0):view.getViewPosition();
        settingsOpening=false;
        settingsContent.removeAll();
        List<JComponent> parts=new ArrayList<>();
        parts.add(aboutBox());

        // Bitwig Studio: found (its version and folder; the full path as the tooltip), or what to do.
        Path exe=service.config().bitwigExecutable();
        boolean found=exe!=null&&Files.isRegularFile(exe);
        String version=st.maps.inUse()!=null?st.maps.inUse().bitwig():st.maps.installedVersion();
        SettingsRows.Row bitwig;
        if(found){
            FlatButton change=new FlatButton("Change…");change.setEnabled(!busy&&!sessionRunning);change.addActionListener(e->chooseBitwig());
            Path folder=exe.getParent();
            bitwig=new SettingsRows.Row("Bitwig Studio"+(version==null?"":" "+version),
                (folder==null?exe:folder)+"  ·  "+AppText.NAME+" starts it when you press Load",change).tip(exe.toString());
        }else{
            FlatButton locate=new FlatButton("Locate…",Kind.PRIMARY);locate.setEnabled(!busy&&!sessionRunning);locate.addActionListener(e->chooseBitwig());
            bitwig=new SettingsRows.Row(exe==null?"Choose Bitwig Studio":"Bitwig Studio isn't found",
                exe==null?AppText.NAME+" starts it when you press Load":"Nothing at "+exe,locate).titleColour(FAULT);
            if(exe!=null)bitwig.tip(exe.toString());
        }
        parts.add(SettingsRows.heading("Bitwig Studio",null));
        parts.add(SettingsRows.box(bitwig));

        parts.add(SettingsRows.heading("Appearance",null));
        parts.add(appearanceBox());

        sourcesHeading=SettingsRows.heading("Sources",sourcesCheckAll);
        parts.add(sourcesHeading);
        parts.add(sourcesBox);
        fillSourceRows();
        parts.add(SettingsRows.note("GitHub repositories whose releases fill the Available tabs. Right-click a source for more."));

        foldersHeading=SettingsRows.heading("Device folders",null);
        parts.add(foldersHeading);
        parts.addAll(deviceFolderParts());

        parts.add(SettingsRows.heading("Updates",null));
        parts.add(updatesBox());

        // Troubleshooting: the Debug Mode box, where the settings are, and deleting them.
        showDebug.setEnabled(!sessionRunning);
        BmlPaths paths=service.paths();
        FlatButton open=new FlatButton("Open");open.setEnabled(Files.isDirectory(paths.configDir));open.addActionListener(e->openFolder(paths.configDir));
        FlatButton delete=new FlatButton("Delete…",Kind.DANGER);delete.addActionListener(e->deleteSettingsFolder());
        SettingsRows.Row deleteRow=new SettingsRows.Row("Delete "+AppText.NAME+"'s settings",paths.perUser
            ?"Every copy of "+AppText.NAME+" on this computer loses its settings; Bitwig has to be closed"
            :"This test install keeps its own settings, which go with it",delete);
        if(!paths.perUser)deleteRow.dimmed();
        parts.add(SettingsRows.heading("Troubleshooting",null));
        parts.add(SettingsRows.box(
            new SettingsRows.Row("Show Debug Mode beside Load",sessionRunning?"Can't change while a session runs"
                :"Records traces for finding problems in mods; off each time "+AppText.NAME+" opens",showDebug),
            new SettingsRows.Row("Settings folder",paths.configDir.toString(),open).tip(paths.configDir.toString()),
            deleteRow));

        settingsContent.add(SettingsRows.column(parts),BorderLayout.NORTH);
        settingsContent.revalidate();settingsContent.repaint();
        SettingsRows.refocus(settingsContent,focus);
        JComponent toHeading=scrollToSources?sourcesHeading:scrollToFolders?foldersHeading:null;scrollToSources=false;scrollToFolders=false;
        SwingUtilities.invokeLater(()->{
            settingsContent.validate();
            if(toHeading!=null&&toHeading.getParent()!=null){
                // The heading at the top of the view.
                Rectangle r=SwingUtilities.convertRectangle(toHeading.getParent(),toHeading.getBounds(),settingsContent);
                JViewport v=(JViewport)SwingUtilities.getAncestorOfClass(JViewport.class,settingsContent);
                if(v!=null)r.height=Math.max(r.height,v.getHeight());
                settingsContent.scrollRectToVisible(r);
            }else if(view!=null){
                // A refill (a setting changed, a check finished) keeps the page where it was; opening it starts at the top.
                int most=Math.max(0,settingsContent.getHeight()-view.getHeight());
                view.setViewPosition(new Point(0,Math.min(at.y,most)));
            }
        });
    }
    /** Set when the Settings page is opened (it starts at the top); a refill keeps its place. */
    private boolean settingsOpening;
    /** About, at the top: the mark, the name, the tagline, the version and the not-affiliated line; GitHub and Acknowledgements. */
    private JComponent aboutBox(){
        JPanel hero=new JPanel(new BorderLayout(18,0));hero.setOpaque(false);hero.setBorder(new EmptyBorder(18,SettingsRows.SIDE,18,SettingsRows.SIDE-8));
        JLabel mark=new JLabel(markIcon(44));mark.setVerticalAlignment(SwingConstants.TOP);mark.setBorder(new EmptyBorder(2,0,0,0));
        JPanel words=new JPanel();words.setOpaque(false);words.setLayout(new BoxLayout(words,BoxLayout.Y_AXIS));
        SettingsRows.Text name=new SettingsRows.Text(AppText.NAME,semibold(20),TEXT),
            tagline=new SettingsRows.Text(AppText.TAGLINE,ui(14),MUTED),
            version=new SettingsRows.Text("Version: "+BmlService.VERSION,ui(13),TEXT),
            affiliation=new SettingsRows.Text(AppText.NOT_AFFILIATED,ui(12),DIM);
        for(JComponent c:List.<JComponent>of(name,tagline,version,affiliation)){c.setAlignmentX(0);if(words.getComponentCount()>0)words.add(Box.createVerticalStrut(4));words.add(c);}
        FlatButton github=new FlatButton("GitHub");github.addActionListener(e->openLink(AppText.GITHUB));
        FlatButton thanks=new FlatButton("Acknowledgements…");thanks.addActionListener(e->openAcknowledgements());
        JPanel buttons=new JPanel(new FlowLayout(FlowLayout.RIGHT,8,0));buttons.setOpaque(false);buttons.add(github);buttons.add(thanks);
        JPanel right=new JPanel(new GridBagLayout());right.setOpaque(false);right.add(buttons);
        hero.add(mark,BorderLayout.WEST);hero.add(words,BorderLayout.CENTER);hero.add(right,BorderLayout.EAST);
        JPanel box=SettingsRows.box(hero);
        box.setBorder(new EmptyBorder(0,0,0,0));
        JPanel top=new JPanel(new BorderLayout()){@Override public Dimension getMaximumSize(){return new Dimension(Integer.MAX_VALUE,getPreferredSize().height);}};
        top.setOpaque(false);top.setBorder(new EmptyBorder(18,0,0,0));top.add(box);
        return top;
    }
    /** Appearance: the look (dimmed while Match my Bitwig theme is on), Match my Bitwig theme, the skins folder.
     *  A problem reading the look turns the line of the row in use red; the full list is on Errors. */
    private JComponent appearanceBox(){
        List<Skins.Look> looks=Skins.looks(service.paths());
        String chosen=service.config().look();
        if(looks.stream().noneMatch(l->l.id().equals(chosen))&&chosen.startsWith(Skins.SKIN))
            looks.add(new Skins.Look(chosen,chosen.substring(Skins.SKIN.length())+" (missing)"));
        JComboBox<Skins.Look> box=combo(looks.toArray(Skins.Look[]::new));
        fillingLook=true;
        for(Skins.Look l:looks)if(l.id().equals(chosen)||(chosen.isEmpty()&&l.id().equals(Skins.PATCHBAY)))box.setSelectedItem(l);
        if(box.getSelectedIndex()<0)box.setSelectedIndex(0);
        fillingLook=false;
        box.addActionListener(e->{if(!fillingLook&&box.getSelectedItem() instanceof Skins.Look l)chooseLook(l.id());});
        box.setPreferredSize(new Dimension(Math.max(200,box.getPreferredSize().width),CONTROL_HEIGHT));box.setMaximumSize(box.getPreferredSize());
        box.getAccessibleContext().setAccessibleName("Look");
        boolean match=service.config().matchTheme();
        SettingsRows.Row look=new SettingsRows.Row("Look",match?"Off while Match my Bitwig theme is on"
            :AppText.NAME+"'s colours: Original or a skin from the skins folder",box);
        if(match)look.dimmed();
        Switch matchSwitch=new Switch("Match my Bitwig theme",match);
        matchSwitch.addActionListener(e->chooseMatchTheme(matchSwitch.isSelected()));
        SettingsRows.Row matchRow=new SettingsRows.Row("Match my Bitwig theme","Follows the theme chosen in Framework: Themes, instead of the look",matchSwitch);
        if(!lookNotes.isEmpty()){
            SettingsRows.Row inUse=match?matchRow:look;
            String first=lookNotes.get(0).endsWith(".")?lookNotes.get(0).substring(0,lookNotes.get(0).length()-1):lookNotes.get(0);
            inUse.line.setText(first+(lookNotes.size()>1?" (and "+(lookNotes.size()-1)+" more on Errors)":""));
            inUse.lineColour(FAULT).tip(String.join("\n",lookNotes));
        }
        Path skins=Skins.userFolder(service.paths());
        FlatButton folder=new FlatButton("Open");
        folder.addActionListener(e->{
            try{Files.createDirectories(skins);}catch(IOException ex){setStatus("The skins folder can't be made: "+ex.getMessage());return;}
            openFolder(skins);
        });
        return SettingsRows.box(look,matchRow,new SettingsRows.Row("Skins folder",skins.toString(),folder).tip(skins.toString()));
    }
    /** Updates: Patchbay's own version and what to do about it, checking when it opens, release notes, restoring. */
    private JComponent updatesBox(){
        Switch checkOnOpen=new Switch("Check for updates when "+AppText.NAME+" opens",service.config().checkOnOpen());
        checkOnOpen.addActionListener(e->{
            service.config().setCheckOnOpen(checkOnOpen.isSelected());
            try{service.config().save();}catch(IOException ex){setStatus("The setting couldn't be saved: "+ex.getMessage());}
        });
        String ready=readyUpdate(),newer=PatchbayReleases.update(releaseInfo,JavaPreparer.LOADER_VERSION);
        boolean free=!updateBusy&&updateWait==null&&!updater.helperWaiting();
        SettingsRows.Row self;
        if(ready!=null||newer!=null){
            FlatButton update=new FlatButton(ready!=null?"Install Now…":"Update…",Kind.PRIMARY);
            update.setEnabled(free);update.addActionListener(e->updateClicked());
            self=ready!=null
                ?new SettingsRows.Row(AppText.NAME+" "+ready+" is ready","It installs when you close "+AppText.NAME+", or now",update)
                :new SettingsRows.Row(AppText.NAME+" "+newer+" is available","You have "+JavaPreparer.LOADER_VERSION+"; your mods, maps, sessions and settings stay as they are",update);
        }else{
            FlatButton checkNow=new FlatButton(sourcesRefreshing||releasesChecking?"Checking…":"Check Now");
            checkNow.setEnabled(!sourcesRefreshing&&!releasesChecking);checkNow.addActionListener(e->{refreshSources(true,false);fillSettings();});
            self=new SettingsRows.Row(AppText.NAME+" "+JavaPreparer.LOADER_VERSION,releaseInfo.checked()>0?"Up to date":"Not checked for updates yet",checkNow);
        }
        String notes=newer!=null&&releaseInfo.latestUrl()!=null?releaseInfo.latestUrl():AppText.GITHUB+"/releases";
        SettingsRows.TextButton open=new SettingsRows.TextButton("Open  ↗");open.setFont(ui(13));open.addActionListener(e->openLink(notes));
        List<JComponent> rows=new ArrayList<>(List.of(self,
            new SettingsRows.Row("Check for updates when "+AppText.NAME+" opens","Looks for new versions of "+AppText.NAME+", maps, mods, devices, themes, fonts and icons; never installs on its own",checkOnOpen),
            new SettingsRows.Row("Release notes","What's new in each version, on GitHub",open)));
        String prev=updater.previousVersion();
        if(prev!=null){
            FlatButton restore=new FlatButton("Restore…");restore.setEnabled(free);restore.addActionListener(e->restorePrevious());
            rows.add(new SettingsRows.Row("Restore "+AppText.NAME+" "+prev,"Kept from the last update; puts it back in place of this version and restarts",restore));
        }
        return SettingsRows.box(rows.toArray(JComponent[]::new));
    }
    /** The Sources heading (Sources… on the Available tabs scrolls to it) and box. */
    private JComponent sourcesHeading;
    private final JPanel sourcesBox=SettingsRows.box();
    private boolean scrollToSources;
    private final FlatButton sourcesCheckAll=new FlatButton("Check All");
    private final SettingsRows.TextButton addSource=new SettingsRows.TextButton("+  Add Source…");
    /** The Sources box's rows: each source with what it gives and when it was checked, its switch turning it
     *  on or off (right-click for the rest); then Add Source…. Filled again as checks go. */
    private final Map<String,Switch> sourceSwitches=new HashMap<>();
    /** While a source's menu is open its rows aren't rebuilt (that would close it): the refill waits until it closes. */
    private boolean sourceMenuOpen,sourceRowsWaiting;
    private void fillSourceRows(){
        if(sourceMenuOpen){sourceRowsWaiting=true;return;}
        sourceRowsWaiting=false;
        String focus=SettingsRows.focusKey(sourcesBox);
        sourceSwitches.clear();
        List<JComponent> rows=new ArrayList<>();
        for(Sources.Source s:sources.sources()){
            String[] t=sourceText(s);
            List<String> parts=new ArrayList<>();
            if(s.builtIn())parts.add("Built-in");
            if(!t[0].isEmpty())parts.add(t[0]);
            if(!t[1].isEmpty())parts.add(t[1]);
            if(s.on()&&s.prereleases())parts.add("pre-releases included");
            String line=String.join("  ·  ",parts);
            // Never disabled while Patchbay is busy (that would take the keyboard off it): a turn then is undone.
            Switch on=new Switch(s.repo(),s.on());
            on.addActionListener(e->{
                if(busy){on.setSelected(!on.isSelected());setStatus("Sources can't change while "+AppText.NAME+" is busy.");return;}
                changeSource(new Sources.Source(s.repo(),on.isSelected(),s.prereleases()));
            });
            sourceSwitches.put(s.repo().toLowerCase(Locale.ROOT),on);
            SettingsRows.Row row=new SettingsRows.Row(s.repo(),line,on);
            if(!s.on())row.titleColour(DIM);
            if(t[2]!=null)row.lineColour(t[2].equals("fault")?FAULT:ACCENT);
            if(t[2]!=null&&t[2].equals("fault"))row.tip(t[1]);
            SettingsRows.menu(row,on,()->sourceMenu(s));
            rows.add(row);
        }
        JPanel add=new JPanel(new BorderLayout()){
            @Override public Dimension getPreferredSize(){return new Dimension(10,48);}
            @Override public Dimension getMaximumSize(){return new Dimension(Integer.MAX_VALUE,48);}
        };
        add.setOpaque(false);add.setBorder(new EmptyBorder(0,SettingsRows.SIDE-6,0,SettingsRows.SIDE));
        JPanel wrap=new JPanel(new GridBagLayout());wrap.setOpaque(false);wrap.add(addSource);
        add.add(wrap,BorderLayout.WEST);
        rows.add(add);
        SettingsRows.fill(sourcesBox,rows.toArray(JComponent[]::new));
        // A refill (a check finishing, a switch turned) keeps the keyboard where it was.
        SettingsRows.refocus(sourcesBox,focus);
    }
    // ---- Device folders ----
    /** The Device folders heading (Device folders… scrolls to it). */
    private JComponent foldersHeading;
    private boolean scrollToFolders;
    /**
     * The Device folders section of Settings (Framework: Nitro Devices' config): the save folders, one per kind, where
     * devices, modules and modulators go that are installed with Patchbay or made with mods, each the Nitro Devices folder until another is chosen;
     * then the additional folders it checks (Remove on each, Add Folder… last); right-click a row to open its folder. What it does is in the docs
     * (docs/devices.md, Nitro Devices' README). Every change is written at once and used from the next Load.
     */
    private List<JComponent> deviceFolderParts(){
        List<JComponent> parts=new ArrayList<>();
        FolderListConfig config=DeviceFoldersTool.config(service.paths().mods);
        if(config==null){parts.add(SettingsRows.note("Framework: Nitro Devices isn't installed: it uses these folders."));return parts;}
        PackageInventory.Entry nd=modEntries().stream().filter(e->config.modId.equals(e.id)).findFirst().orElse(null);
        Map<String,String> targets;
        try{targets=config.targets();}catch(IOException ex){targets=Map.of();}
        List<JComponent> saveRows=new ArrayList<>();
        for(String kind:FolderListConfig.KINDS){
            String title=Character.toUpperCase(kind.charAt(0))+kind.substring(1)+"s folder";
            String entry=targets.get(kind);
            String chosen=entry==null?null:config.absolute(entry);
            boolean there=chosen!=null&&Files.isDirectory(Path.of(chosen));
            Path own=config.ownFolder(kind);
            String shown=entry==null?shownFolder(own):chosen==null?entry:shownFolder(Path.of(chosen));
            FlatButton browse=new FlatButton("Browse…");
            browse.addActionListener(e->{
                Path picked=NativeFilePicker.openFolder(frame,DeviceFoldersTool.ID,"Choose the "+title.toLowerCase(Locale.ROOT));
                if(picked!=null)chooseDeviceFolder(kind,picked);
            });
            SettingsRows.Row row;
            if(entry!=null){
                FlatButton back=new FlatButton("Use Nitro Devices folder");
                back.setToolTipText(own.toString());
                back.addActionListener(e->chooseDeviceFolder(kind,null));
                row=new SettingsRows.Row(title,there?shown:"Not found, so nothing installs here: "+shown,back,browse);
                if(!there)row.lineColour(FAULT);
                row.tip(there?chosen:"Not found: "+(chosen==null?entry:chosen)+". Until it is back, installing "+kind+"s is refused, and mods save theirs in "+own);
            }else row=new SettingsRows.Row(title,shown,browse).tip(own.toString());
            folderMenu(row,browse,entry==null?own:chosen==null?null:Path.of(chosen),entry==null||there?kind:null);
            saveRows.add(row);
        }
        parts.add(SettingsRows.box(saveRows.toArray(JComponent[]::new)));
        parts.add(SettingsRows.note("What you install with "+AppText.NAME+" goes here, in a folder per source, and so does what you make with mods."));
        parts.add(SettingsRows.heading("Additional folders to check",null));
        List<JComponent> rows=new ArrayList<>();
        List<String> folders;
        try{folders=config.read();}catch(IOException ex){folders=List.of();rows.add(new SettingsRows.Row("The folder list can't be read",ex.getMessage()).titleColour(FAULT));}
        Map<String,FolderListConfig.FolderState> states=config.checkListed(new LinkedHashSet<>(folders));
        List<String> kept;try{kept=config.kept();}catch(IOException ex){kept=List.of();}
        for(String folder:folders){
            FolderListConfig.FolderState s=states.getOrDefault(folder,FolderListConfig.FolderState.OK);
            String full=config.absolute(folder);
            // where the folder is, not how the entry was written: a portable mod's list is saved relative at its next change
            String base=PortablePaths.base(config.portable&&full!=null?config.paths.portable(Path.of(full)):folder);
            String line=s==FolderListConfig.FolderState.MISSING?"Not found":s==FolderListConfig.FolderState.UNREADABLE?"Can't be read"
                :kept.contains(folder)?"Used before, and still checked: it has devices in it"
                :full!=null&&base!=null?"Saved inside "+("settings".equals(base)?"Patchbay's settings folder":"install".equals(base)?"the Patchbay folder":"the components folder")+", so it moves with it":"";
            FlatButton remove=new FlatButton("Remove");
            remove.addActionListener(e->{
                try{DeviceFoldersTool.remove(config,folder);setStatus("Removed "+(full==null?folder:full)+"; used from the next Load.");}
                catch(IOException ex){setStatus("The folder list couldn't be saved: "+ex.getMessage());}
                foldersChanged();
            });
            SettingsRows.Row row=new SettingsRows.Row(full==null?folder:full,line.isEmpty()?null:line,remove).tip(full==null?folder:full);
            if(s!=FolderListConfig.FolderState.OK)row.lineColour(FAULT);
            folderMenu(row,remove,full==null?null:Path.of(full),null);
            rows.add(row);
        }
        SettingsRows.TextButton add=new SettingsRows.TextButton("+  Add Folder…");
        add.addActionListener(e->{
            Path picked=NativeFilePicker.openFolder(frame,DeviceFoldersTool.ID,"Choose a folder with your devices");
            if(picked==null)return;
            String folder=picked.toAbsolutePath().normalize().toString();
            try{
                if(DeviceFoldersTool.add(config,picked)==null)setStatus(folder+" is already listed.");
                else setStatus("Added "+folder+"; used from the next Load.");
            }catch(IOException ex){setStatus("The folder list couldn't be saved: "+ex.getMessage());}
            foldersChanged();
        });
        JPanel addRow=new JPanel(new BorderLayout()){
            @Override public Dimension getPreferredSize(){return new Dimension(10,48);}
            @Override public Dimension getMaximumSize(){return new Dimension(Integer.MAX_VALUE,48);}
        };
        addRow.setOpaque(false);addRow.setBorder(new EmptyBorder(0,SettingsRows.SIDE-6,0,SettingsRows.SIDE));
        JPanel wrap=new JPanel(new GridBagLayout());wrap.setOpaque(false);wrap.add(add);
        addRow.add(wrap,BorderLayout.WEST);
        rows.add(addRow);
        parts.add(SettingsRows.box(rows.toArray(JComponent[]::new)));
        if(nd==null||!ticked(nd))parts.add(SettingsRows.note("Framework: Nitro Devices uses these folders: tick it in Mods for them to be checked."));
        return parts;
    }
    /** A Device folders row's right-click menu (also Shift+F10 and the context-menu key on {@code key}): Open, when the folder is there;
     *  on a save folder ({@code kind}; null for the others), moving in what was installed elsewhere. */
    private void folderMenu(SettingsRows.Row row,JComponent key,Path folder,String kind){
        boolean there=folder!=null&&Files.isDirectory(folder);
        SettingsRows.menu(row,key,()->{
            JPopupMenu m=popupMenu();
            m.add(menuItem("Open",there?null:"Can't: the folder isn't there",there,()->openFolder(folder)));
            if(kind!=null){
                boolean some=devices.records().values().stream().anyMatch(r->r.kind().equals(kind)&&!r.base().equals(folder)&&Files.exists(r.file()));
                m.add(menuItem("Move Installed "+Character.toUpperCase(kind.charAt(0))+kind.substring(1)+"s Here…",
                    sessionRunning?"Can't: close Bitwig first":some?null:"Can't: none are in another folder",some&&!sessionRunning&&!busy,
                    ()->runAsync("Checking the installed "+kind+"s",false,()->{List<Devices.Record> found=devices.movable(kind,folder);return new Devices.FolderChange(folder,found,List.of(),false,devices.loads(found));},c->askToMove(kind,c))));
            }
            return m;
        });
    }
    private static String count(int n,String kind){return n+" "+kind+(n==1?"":"s");}
    /** Browse… and Use Nitro Devices folder ({@code picked} null): saves the choice, then offers to move what is installed. */
    private void chooseDeviceFolder(String kind,Path picked){
        if(busy){setStatus("The folder can't change while "+AppText.NAME+" is busy.");return;}
        runAsync("Changing the "+kind+"s folder",false,()->devices.choose(kind,picked),c->{
            foldersChanged();
            String now="New "+kind+"s go in "+(picked==null?"the Nitro Devices folder":c.folder())+(c.kept()?". The old folder is still checked, as it has devices in it.":"; used from the next Load.");
            holdStatus(now);
            if(!c.away().isEmpty())PromptDialog.inform(frame,count(c.away().size(),kind)+" can't be reached",
                (c.away().size()==1?"A "+kind+" you installed is":count(c.away().size(),kind)+" you installed are")+" in a folder that isn't there now:\n"+places(c.away())
                +"\n\nNothing there changes. To use "+(c.away().size()==1?"it":"them")+" again, reconnect the folder and add it to Additional folders to check.");
            if(!c.movable().isEmpty()&&sessionRunning)holdStatus(now+" To move the "+count(c.movable().size(),kind)+" installed before, close Bitwig, then right-click the folder.");
            else if(!c.movable().isEmpty())askToMove(kind,c);
        });
    }
    /** A status that stays through the read that follows when a picker or question closes and the window has the focus again. */
    private void holdStatus(String s){heldStatus=s;heldUntil=System.currentTimeMillis()+5000;setStatus(s);}
    private String heldStatus;private long heldUntil;
    /** The folders installed devices are in, one per line. */
    private static String places(List<Devices.Record> records){
        List<String> all=records.stream().map(r->r.base().toString()).distinct().toList();
        return String.join("\n",all.subList(0,Math.min(4,all.size())))+(all.size()>4?"\nand "+(all.size()-4)+" more":"");
    }
    private void askToMove(String kind,Devices.FolderChange c){
        List<Devices.Record> records=c.movable();Path to=c.folder();
        if(records.isEmpty()){setStatus("No installed "+kind+"s to move.");return;}
        if(sessionRunning){setStatus("Close Bitwig first: it may be using them.");return;}
        int n=records.size();
        String them=n==1?"it":"them",what=count(n,kind);
        PromptDialog d=new PromptDialog(frame,"Move "+what+"?",
            (n==1?"A "+kind+" you installed with "+AppText.NAME+" is":what+" you installed with "+AppText.NAME+" are")+" in:\n"+places(records)
                +"\n\nMove "+them+" to the "+Character.toUpperCase(kind.charAt(0))+kind.substring(1)+"s folder?\n"+to,
            c.loads()?"Anything that stays in the old "+(records.stream().map(Devices.Record::base).distinct().count()==1?"folder":"folders")+" still loads.":null,n==1?"Move It":"Move Them",n==1?"Leave It":"Leave Them",false);
        if(!d.ask()){holdStatus("The "+(n==1?kind+" stays where it is":what+" stay where they are")+(c.loads()?n==1?" and still loads.":" and still load.":"."));return;}
        runAsync("Moving "+what,false,()->devices.move(records),m->{
            foldersChanged();
            holdStatus(((m.moved()>0?"Moved "+count(m.moved(),kind)+" to "+to+"; used from the next Load. ":"")+(m.stayed().isEmpty()?"":String.join(". ",m.stayed())+".")).strip());
        });
    }
    /** A folder as the section shows it: inside the Patchbay folder, from there; elsewhere, in full. */
    private String shownFolder(Path folder){
        Path f=folder.toAbsolutePath().normalize(),root=service.paths().root.toAbsolutePath().normalize();
        return f.startsWith(root)&&!f.equals(root)?root.relativize(f).toString():f.toString();
    }
    /** After a change in Device folders: the section, Errors' folder checks and the Devices page read again. */
    private void foldersChanged(){
        fillSettings();runToolChecks(null);readDevices(null);
    }
    /** Sources… (on the Available tabs): Settings, at its Sources. */
    private void showSources(){
        scrollToSources=true;closeReader();activate(Page.SETTINGS);
    }
    // ---- Look ----
    /** What was found reading the chosen look ({@link #applyLook}); also on Errors as warnings. */
    private List<String> lookNotes=List.of();
    private boolean fillingLook;
    /** The look's problems as Errors entries (warnings: the window falls back to Original colours for what can't be read). */
    private void updateLookIssues(){
        lookIssues();
        st.recompute();
        if(page==Page.ERRORS)fillErrors();
        updateNav();updateErrorStrip();
    }
    private void lookIssues(){
        st.lookIssues.clear();
        Path where=service.config().matchTheme()?service.paths().root.resolve("components"):Skins.userFolder(service.paths());
        for(String n:lookNotes)st.lookIssues.add(new PackageInventory.Issue("LOOK_PROBLEM",PackageInventory.Severity.WARNING,where,n,
            service.config().matchTheme()?"Choose another theme in Framework: Themes, or turn off Match my Bitwig theme in Settings."
                :"Fix the skin file, or choose another look in Settings › Appearance."));
    }
    private void chooseLook(String id){
        String previous=service.config().look();
        service.config().setLook(id);
        try{service.config().save();}
        catch(IOException ex){service.config().setLook(previous);setStatus("The look couldn't be saved: "+ex.getMessage());return;}
        applyLook(true);
    }
    private void chooseMatchTheme(boolean match){
        boolean previous=service.config().matchTheme();
        service.config().setMatchTheme(match);
        try{service.config().save();}
        catch(IOException ex){service.config().setMatchTheme(previous);setStatus("The look couldn't be saved: "+ex.getMessage());fillSettings();return;}
        applyLook(true);
    }
    /**
     * Reads the look in use and, when its colours differ from the window's, recolours the window in place.
     * {@code refill}: the Settings page is filled again even when nothing changed (its notes may have).
     */
    private void applyLook(boolean refill){
        Skins.Read r=Skins.read(service.paths(),service.config().lookInUse());
        boolean notesChanged=!r.notes().equals(lookNotes);
        lookNotes=r.notes();
        if(notesChanged)updateLookIssues();
        if(!r.palette().equals(PatchbayStyle.applied())){
            PatchbayStyle.applyPalette(r.palette());
            frame.setIconImages(appIcons());
            String unique=NO_SESSION_WINDOW+UUID.randomUUID(),title=frame.getTitle();
            frame.setTitle(unique);darkTitleBar(frame,unique);frame.setTitle(title);
            // What builds colours into new components builds them again.
            updateNav();updateSelectionBar();updateControls();
            if(loaded)readEverything(false);
            refill=true;
        }
        if((refill||notesChanged)&&page==Page.SETTINGS)fillSettings();
        frame.repaint();
    }

    private void chooseBitwig(){
        Path p=service.config().bitwigExecutable();
        String programs=System.getenv("ProgramFiles");
        Path start=p!=null?p.getParent():BmlPaths.WINDOWS&&programs!=null?Path.of(programs,"Bitwig Studio"):BmlPaths.MAC?Path.of("/Applications"):BmlConfig.LINUX_DEFAULT.getParent();
        String packages=BmlPaths.MAC?System.setProperty("apple.awt.use-file-dialog-packages","true"):null;
        Path chosen;
        try{chosen=NativeFilePicker.open(frame,"bitwig","Choose Bitwig Studio",BmlPaths.WINDOWS?"exe":null,start);}
        finally{if(BmlPaths.MAC){if(packages==null)System.clearProperty("apple.awt.use-file-dialog-packages");else System.setProperty("apple.awt.use-file-dialog-packages",packages);}}
        if(chosen==null)return;
        Path exe=BmlConfig.executableOf(chosen.toAbsolutePath().normalize());
        if(!Files.isRegularFile(exe)){setStatus("That isn't a program: "+exe);return;}
        Path previous=service.config().bitwigExecutable();
        service.config().setBitwigExecutable(exe);
        try{service.config().save();setStatus("Bitwig Studio saved: "+exe);}
        catch(IOException ex){service.config().setBitwigExecutable(previous);setStatus("Bitwig Studio couldn't be saved: "+ex.getMessage());}
        fillSettings();readEverything(false);
    }
    private void changeShowDebug(){
        boolean shown=showDebug.isSelected();
        boolean before=!service.config().hideDebugMode();
        service.config().setHideDebugMode(!shown);
        try{service.config().save();}
        catch(IOException ex){service.config().setHideDebugMode(!before);showDebug.setSelected(before);setStatus("The setting couldn't be saved: "+ex.getMessage());return;}
        if(!shown)debugMode.setSelected(false);
        updateControls();
        setStatus(shown?"Debug Mode is shown beside Load.":"Debug Mode is hidden; launches are normal.");
    }
    private void deleteSettingsFolder(){
        BmlPaths paths=service.paths();
        String refusal=SettingsFolder.deleteRefusal(paths,service.anyBitwigRunning());
        if(refusal!=null){PromptDialog.inform(frame,"Can't delete the settings",refusal);return;}
        if(!PromptDialog.confirm(frame,"Delete "+AppText.NAME+"'s settings?","This deletes the folder "+paths.configDir+" and everything in it: all settings, which mods are ticked, your skins and the files your mods keep there.\n\n"
            +"It also deletes the devices, modules and modulators you installed with "+AppText.NAME+" or made with mods, unless they are in folders you chose elsewhere (Settings › Device folders).",
            "Your projects, devices in other folders, and "+AppText.NAME+"'s own folder with its mods, maps and themes aren't touched. "+AppText.NAME+" closes afterwards.","Delete and Close"))return;
        try{SettingsFolder.delete(paths,service.anyBitwigRunning());frame.dispose();System.exit(0);}
        catch(Exception ex){PromptDialog.inform(frame,"The settings couldn't be deleted",String.valueOf(ex.getMessage()));}
    }

    // =====================================================================================
    // The selection bar and the error strip
    // =====================================================================================
    /** The bar shows the whole description (clicked open); a new selection, a click or Escape closes it. */
    private boolean barExpanded;
    private ClampedText barDescription(String description){
        return barExpanded?new ClampedText(description.strip(),ui(13),TEXT,40).atLeast(2):new ClampedText(description.strip(),ui(13),TEXT,2,true);
    }
    /** A line that opens on click: one line ending in "…" when closed, the whole text (up to six lines) when open.
     *  The bar, the Errors page's detail and the error strip all use it. */
    private static ClampedText opening(String text,Font font,Color color,boolean open){
        return open?new ClampedText(text,font,color,6):new ClampedText(text,font,color,1,true);
    }
    private void toggleBar(boolean open){
        if(barExpanded==open)return;
        barExpanded=open;barShown=null;updateSelectionBar();
    }
    private void buildSelectionBar(){
        // Every click, drag and wheel turn over the bar is the bar's: nothing reaches the rows behind it.
        // A click (not on its buttons) shows the whole description, or closes it again.
        MouseAdapter swallow=new MouseAdapter(){
            @Override public void mouseClicked(MouseEvent e){if(SwingUtilities.isLeftMouseButton(e)&&barOpens())toggleBar(!barExpanded);}
        };
        selectionBar.addMouseListener(swallow);selectionBar.addMouseMotionListener(swallow);selectionBar.addMouseWheelListener(swallow);
        selectionBar.setBackground(ACCENT_SEL);
        selectionBar.setBorder(new CompoundBorder(new MatteBorder(1,0,0,0,ACCENT),new EmptyBorder(8,14,8,14)));
        selectionBar.setVisible(false);
    }
    private String barShown,barBase;
    /** What the bar shows now, as text: the bar is made again only when this changes, so a refresh
     *  (Sessions reads every 1.2 s) never replaces a button while it is being pressed. */
    private String barSignature(){
        StringBuilder b=new StringBuilder(page.name()).append('|').append(busy).append('|').append(sessionRunning);
        switch(page){
            case MODS->{
                int r=modsTable.getSelectedRow();
                if(r<0||r>=modsModel.rows.size())return b.append("none").toString();
                PackageInventory.Entry e=modsModel.get(r);
                b.append(System.identityHashCode(e)).append(ticked(e)).append(isDisabled(e)).append(e.id==null?null:st.neededBy.get(e.id))
                    .append(st.toolProblems.size())
                    .append(st.allIssues.stream().filter(i->i.packagePath().equals(e.directory)).count());
            }
            case GET_MODS->{
                Sources.Row r=selectedGetRow();
                b.append(r==null?"none":rowKey(r)+System.identityHashCode(r)).append(loaded);
            }
            case DEVICES->{Devices.Found f=selectedFound();b.append(f==null?"none":f.file()+"|"+System.identityHashCode(f)).append(deviceUpdate(f)!=null).append(loaded);}
            case GET_DEVICES->{Devices.Row r=selectedDeviceRow();b.append(r==null?"none":r.offering().key()+r.offering().repo()+System.identityHashCode(r)).append(loaded);}
            case THEMES,FONTS,ICONS->{ThemePages t=themePages(page);Themes.Found f=t.selected();b.append(f==null?"none":f.path()+"|"+System.identityHashCode(f)).append(t.update(f)!=null).append(loaded);}
            case GET_THEMES,GET_FONTS,GET_ICONS->{Themes.Row r=themePages(page).selectedRow();b.append(r==null?"none":r.offering().key()+r.offering().repo()+System.identityHashCode(r)).append(loaded);}
            case MAPS->b.append(mapsTable.getSelectedRow()).append(System.identityHashCode(st.maps));
            case ERRORS->{PackageInventory.Issue i=selectedIssue();b.append(i).append(st.toolProblems);}
            case SESSIONS->{
                SessionArchive a=selectedSessionArchive();
                if(a!=null)b.append(a.id).append(a.state()).append(a.ran()).append(a.pid()).append(a.processConfirmedAlive());
            }
            default->{}
        }
        return b.toString();
    }
    private void updateSelectionBar(){
        String signature=barSignature();
        if(barShown!=null&&!signature.equals(barShown)&&!signature.equals(barBase))barExpanded=false;
        barBase=signature;
        signature+=barExpanded?"|open":"";
        if(signature.equals(barShown))return;
        barShown=signature;
        selectionBar.removeAll();
        JComponent[] content=barContent();
        placeSelectionBar();
        if(content==null){selectionBar.setVisible(false);selectionBar.revalidate();pageLayer.repaint();return;}
        showBarContent(content);
    }
    /** The bar for the selected row of this page, or null. */
    private JComponent[] barContent(){
        return switch(page){
            case MODS->modBar();
            case GET_MODS->getBar();
            case DEVICES->devicesBar();
            case GET_DEVICES->getDevicesBar();
            case THEMES,FONTS,ICONS->themePages(page).bar();
            case GET_THEMES,GET_FONTS,GET_ICONS->themePages(page).getBar();
            case MAPS->mapBar();
            case ERRORS->issueBar();
            case SESSIONS->sessionBar();
            default->null;
        };
    }
    private void showBarContent(JComponent[] content){
        PackageInventory.Issue issue=page==Page.ERRORS?selectedIssue():null;
        Color[] look=issue==null?new Color[]{ACCENT_SEL,ACCENT}:severityLook(issue);
        selectionBar.setBackground(look[0]);
        selectionBar.setBorder(new CompoundBorder(new MatteBorder(1,0,0,0,look[1]),new EmptyBorder(8,14,8,14)));
        selectionBar.add(content[0],BorderLayout.CENTER);
        if(content[1]!=null)selectionBar.add(content[1],BorderLayout.EAST);
        selectionBar.setVisible(true);selectionBar.revalidate();selectionBar.repaint();
        if(barFloats())SwingUtilities.invokeLater(()->keepSelectionAboveBar(table(page)));
    }
    /** Mods and Devices: the bar comes up over the page's bottom edge and nothing moves. Elsewhere it sits
     *  above the footer and the page makes room for it. */
    private boolean barFloats(){Section s=section(page);return s!=null&&s.available()!=null;}
    /** Where a click on the bar shows its whole text: the floating bars and the Errors page's detail. */
    private boolean barOpens(){return barFloats()||page==Page.ERRORS;}
    private void placeSelectionBar(){
        boolean floats=barFloats();
        selectionBar.setCursor(Cursor.getPredefinedCursor(barOpens()?Cursor.HAND_CURSOR:Cursor.DEFAULT_CURSOR));
        if(floats&&selectionBar.getParent()!=pageLayer){
            bottomStack.remove(selectionBar);pageLayer.add(selectionBar,JLayeredPane.PALETTE_LAYER);
            bottomStack.revalidate();
        }else if(!floats&&selectionBar.getParent()!=bottomStack){
            pageLayer.remove(selectionBar);bottomStack.add(selectionBar,0);
            bottomStack.revalidate();pageLayer.repaint();
        }
        pageLayer.revalidate();
    }
    /** A list the floating bar covers part of gets that much room at its end (an empty viewport border), so
     *  every row can be scrolled up above the bar; nothing moves. */
    private void fitListsToBar(){
        for(JTable t:List.of(getTable,modsTable,devicesTable,getDevicesTable)){
            if(!(SwingUtilities.getAncestorOfClass(JScrollPane.class,t) instanceof JScrollPane sp))continue;
            int overlap=0;
            if(selectionBar.isVisible()&&selectionBar.getParent()==pageLayer&&sp.isShowing()){
                int spBottom=SwingUtilities.convertPoint(sp,0,sp.getHeight(),pageLayer).y;
                overlap=Math.max(0,Math.min(sp.getHeight(),spBottom-selectionBar.getY()));
            }
            Insets now=sp.getViewportBorder()==null?new Insets(0,0,0,0):sp.getViewportBorder().getBorderInsets(sp);
            if(now.bottom!=overlap){
                sp.setViewportBorder(overlap==0?null:new EmptyBorder(0,0,overlap,0));
                // The room came after the bar: scroll the selected row above it again, now that it can.
                if(overlap>0&&t==table(page))SwingUtilities.invokeLater(()->keepSelectionAboveBar(t));
            }
        }
    }
    /** The selected row is never under the floating bar: it is scrolled up above it. */
    private void keepSelectionAboveBar(JTable table){
        int row=table.getSelectedRow();
        if(row<0||!selectionBar.isVisible()||selectionBar.getParent()!=pageLayer||!(table.getParent() instanceof JViewport view))return;
        pageLayer.validate();
        Rectangle cell=table.getCellRect(row,0,true);
        int barTop=SwingUtilities.convertPoint(pageLayer,0,selectionBar.getY(),view).y;
        Rectangle visible=view.getViewRect();
        int bottom=visible.y+Math.min(visible.height,barTop);
        if(cell.y+cell.height>bottom){
            Point p=view.getViewPosition();
            p.y=Math.max(0,Math.min(cell.y+cell.height-Math.min(visible.height,barTop),table.getHeight()-visible.height));
            view.setViewPosition(p);
        }else if(cell.y<visible.y)table.scrollRectToVisible(cell);
    }
    /** The selection bar's height when closed on Get Mods (it never varies: its text is a fixed four
     *  lines, its buttons a 2×2 grid): the Sources list's rows under it are exactly this tall. */
    private int closedBarHeight(){
        JPanel probe=new JPanel(new BorderLayout());
        probe.setBorder(new EmptyBorder(9,14,8,14)); // the bar's: a 1-pixel accent line, then 8/14 padding
        JPanel text=new JPanel();text.setLayout(new BoxLayout(text,BoxLayout.Y_AXIS));
        text.add(new ClampedText("x",semibold(15),TEXT,1,true));text.add(Box.createVerticalStrut(3));
        text.add(new ClampedText("x",ui(13),TEXT,2,true));text.add(Box.createVerticalStrut(3));
        text.add(new ClampedText("x",ui(12),MUTED,1,true));
        probe.add(text,BorderLayout.CENTER);
        probe.add(buttonGrid(List.of(new FlatButton("Install"),new FlatButton("Open on GitHub"),new FlatButton("README"),new FlatButton("Release Notes")),List.of()),BorderLayout.EAST);
        return probe.getPreferredSize().height;
    }
    /** A bar's buttons in a 2×2 grid on its right, filled row by row, all as wide as the widest label any
     *  of them can show ({@code labels}), so nothing moves between items. */
    private static JPanel buttonGrid(List<FlatButton> buttons,List<String> labels){
        int width=0;
        for(String label:labels)width=Math.max(width,new FlatButton(label).getPreferredSize().width);
        for(FlatButton b:buttons)width=Math.max(width,b.getPreferredSize().width);
        JPanel grid=new JPanel(new GridBagLayout());grid.setOpaque(false);
        GridBagConstraints g=new GridBagConstraints();g.anchor=GridBagConstraints.CENTER;
        for(int i=0;i<buttons.size();i++){
            FlatButton b=buttons.get(i);
            Dimension size=new Dimension(width,b.getPreferredSize().height);
            b.setPreferredSize(size);b.setMinimumSize(size);b.setMaximumSize(size);
            g.gridx=i%2;g.gridy=i/2;g.insets=new Insets(i>=2?6:0,i%2==0?12:8,0,0);
            grid.add(b,g);
        }
        return grid;
    }
    /** The bar's left side: the item's name, then a short muted summary. */
    private static JComponent barText(String title,String detail){return barText(title,null,detail);}
    /** The bar's left side: the item's name, its description (wrapped, at most three lines), then
     *  a small muted line of facts. */
    private static JComponent barText(String title,String description,String detail){
        JPanel p=new JPanel();p.setOpaque(false);p.setLayout(new BoxLayout(p,BoxLayout.Y_AXIS));
        JLabel t=label(title,semibold(15),TEXT),d=label(detail,ui(12),MUTED);
        t.setAlignmentX(0);d.setAlignmentX(0);
        p.add(t);
        if(description!=null&&!description.isBlank()){
            ClampedText text=new ClampedText(description.strip(),ui(13),TEXT,3);text.setAlignmentX(0);
            p.add(Box.createVerticalStrut(3));p.add(text);
        }
        p.add(Box.createVerticalStrut(3));p.add(d);
        p.setMinimumSize(new Dimension(80,0));
        return p;
    }

    /** Text wrapped to the width it is given, at most {@code maxLines} lines; the last line of a
     *  longer text ends in "…". */
    private static final class ClampedText extends JComponent {
        private final String text;private final int maxLines;private final boolean fixed;private int minLines=1;
        /** Never fewer than {@code lines} tall (an opened bar is never smaller than the closed one). */
        ClampedText atLeast(int lines){minLines=lines;return this;}
        ClampedText(String text,Font font,Color color,int maxLines){this(text,font,color,maxLines,false);}
        /** {@code fixed}: always {@code maxLines} tall, however short the text, so a bar never changes height. */
        ClampedText(String text,Font font,Color color,int maxLines,boolean fixed){
            this.text=text.replaceAll("\\s+"," ");this.maxLines=maxLines;this.fixed=fixed;setFont(font);setForeground(color);
        }
        @Override public javax.accessibility.AccessibleContext getAccessibleContext(){
            if(accessibleContext==null){
                accessibleContext=new AccessibleJComponent(){
                    @Override public javax.accessibility.AccessibleRole getAccessibleRole(){return javax.accessibility.AccessibleRole.LABEL;}
                };
                accessibleContext.setAccessibleName(text);
            }
            return accessibleContext;
        }
        private int lineHeight(){return getFontMetrics(getFont()).getHeight();}
        @Override public Dimension getPreferredSize(){
            int w=getWidth()>0?getWidth():560;
            return new Dimension(80,lineHeight()*(fixed?maxLines:Math.max(minLines,lines(w).size())));
        }
        @Override public Dimension getMinimumSize(){return new Dimension(0,getPreferredSize().height);}
        @Override public Dimension getMaximumSize(){return new Dimension(Integer.MAX_VALUE,getPreferredSize().height);}
        @Override public void setBounds(int x,int y,int w,int h){
            int before=getWidth()>0?lines(getWidth()).size():-1;
            super.setBounds(x,y,w,h);
            // The height follows the width: a new width that changes the line count lays the bar out again.
            if(!fixed&&w>0&&lines(w).size()!=before&&lines(w).size()*lineHeight()!=h)SwingUtilities.invokeLater(this::revalidate);
        }
        private List<String> lines(int width){
            FontMetrics fm=getFontMetrics(getFont());
            List<String> out=new ArrayList<>();
            String rest=text;
            while(!rest.isEmpty()&&out.size()<maxLines){
                int n=fit(fm,rest,width);
                if(n>=rest.length()){out.add(rest);rest="";break;}
                int cut=rest.lastIndexOf(' ',n);
                if(cut<=0)cut=Math.max(1,n);
                out.add(rest.substring(0,cut).stripTrailing());
                rest=rest.substring(cut).stripLeading();
            }
            if(!rest.isEmpty()&&!out.isEmpty()){
                String last=out.get(out.size()-1)+" "+rest,dots="…";
                int n=fit(fm,last,width-fm.stringWidth(dots));
                int cut=last.lastIndexOf(' ',n);
                out.set(out.size()-1,(cut>n/2?last.substring(0,cut):last.substring(0,Math.max(0,n))).stripTrailing()+dots);
            }
            return out;
        }
        /** How many characters of {@code s} fit in {@code width}. */
        private static int fit(FontMetrics fm,String s,int width){
            if(fm.stringWidth(s)<=width)return s.length();
            int lo=0,hi=s.length();
            while(lo<hi){int mid=(lo+hi+1)/2;if(fm.stringWidth(s.substring(0,mid))<=width)lo=mid;else hi=mid-1;}
            return lo;
        }
        @Override protected void paintComponent(Graphics gr){
            Graphics2D g=(Graphics2D)gr.create();
            Object hints=Toolkit.getDefaultToolkit().getDesktopProperty("awt.font.desktophints");
            if(hints instanceof Map<?,?> m)g.addRenderingHints(m);
            else g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setFont(getFont());g.setColor(PatchbayStyle.readable(getForeground(),PatchbayStyle.backdrop(this),PatchbayStyle.TEXT_MIN));
            FontMetrics fm=g.getFontMetrics();
            int y=fm.getAscent();
            for(String line:lines(getWidth())){g.drawString(line,0,y);y+=fm.getHeight();}
            g.dispose();
        }
    }

    /** The Mods bar: the same height and the same three buttons in the same places for every mod.
     *  Name and version on one line, the description clamped to two lines (always two tall), one line
     *  of facts; README (greyed when the mod has none), Open Folder, Disable/Enable Mod, equal widths.
     *  Framework: Nitro Devices also has Device folders… to their left. */
    private JComponent[] modBar(){
        int row=modsTable.getSelectedRow();
        if(row<0||row>=modsModel.rows.size())return null;
        PackageInventory.Entry e=modsModel.get(row);
        boolean off=isDisabled(e);
        String why=off?null:whyNotDisable(e);
        List<String> summary=new ArrayList<>();
        summary.add(e.id==null?"no ID":"ID "+e.id);
        if(off)summary.add("disabled: never loaded, its errors hidden");
        if(!e.requires.isEmpty())summary.add("needs "+names(e.requires.keySet()));
        long issues=st.allIssues.stream().filter(i->i.packagePath().equals(e.directory)).count();
        if(issues>0)summary.add(issues+(issues==1?" issue":" issues"));
        if(why!=null&&e.id!=null)summary.add("can't be disabled: "+why);
        String title=e.name+(e.version.isBlank()?"":"  "+e.version);

        JPanel text=new JPanel();text.setOpaque(false);text.setLayout(new BoxLayout(text,BoxLayout.Y_AXIS));
        ClampedText t=new ClampedText(title,semibold(15),TEXT,1,true);
        ClampedText d=barDescription(e.description);
        ClampedText f=opening(String.join("  ·  ",summary),ui(12),MUTED,barExpanded);
        for(JComponent c:List.of(t,d,f)){c.setAlignmentX(0);}
        text.add(t);text.add(Box.createVerticalStrut(3));text.add(d);text.add(Box.createVerticalStrut(3));text.add(f);
        text.setMinimumSize(new Dimension(80,0));

        FlatButton readme=new FlatButton("README");
        readme.setEnabled(e.documentation!=null);readme.addActionListener(x->{if(e.documentation!=null)openReadme(e);});
        FlatButton open=new FlatButton("Open Folder");open.addActionListener(x->openFolder(e.directory));
        FlatButton toggle=new FlatButton(off?"Enable Mod":"Disable Mod");
        toggle.addActionListener(x->{if(off)enableMod(e);else disableMod(e);});
        toggle.setEnabled(e.id!=null&&!busy&&why==null);
        // As on Available: the action and the mod's place on top, its documents below; a mod with an update
        // from its source gets Update there (Device Folders… is on Devices).
        List<FlatButton> all=new ArrayList<>(List.of(toggle,open,readme));
        Sources.Row u=updateRow(e);
        if(u!=null){
            FlatButton up=new FlatButton("Update",Kind.PRIMARY);up.setEnabled(!busy&&loaded);up.addActionListener(x->installRows(List.of(u)));all.add(0,up);
        }
        return new JComponent[]{text,buttonGrid(all,List.of("README","Open Folder","Disable Mod","Enable Mod","Update"))};
    }
    private void openReadme(PackageInventory.Entry e){
        try{
            reader.showMarkdown(e.name,"README · "+e.version,SafeMarkdown.load(e.documentation),e.documentation,e.directory);
            rootCards.show(root,"reader");
        }catch(IOException ex){setStatus("The README couldn't be read: "+ex.getMessage());}
    }
    /** ACKNOWLEDGEMENTS.md from Patchbay's folder. Its first line is its title, which the reader's bar already shows. */
    private void openAcknowledgements(){
        Path folder=service.paths().root,file=folder.resolve("ACKNOWLEDGEMENTS.md");
        String text;
        try{text=SafeMarkdown.load(file).replaceFirst("^\\uFEFF?#[ \\t][^\\r\\n]*\\s*","");}
        catch(IOException ex){
            text=Files.exists(file)?file.getFileName()+" in "+AppText.NAME+"'s folder can't be read.":file.getFileName()+" isn't in "+AppText.NAME+"'s folder.";
        }
        reader.showMarkdown("Acknowledgements",AppText.NAME+" "+BmlService.VERSION,text,file,folder);
        rootCards.show(root,"reader");
    }
    private void closeReader(){rootCards.show(root,"main");}

    private JComponent[] mapBar(){
        int row=mapsTable.getSelectedRow();
        if(row<0||row>=mapsModel.items.size())return null;
        MapPacks.Pack p=mapsModel.get(row);
        String title=p.problem()!=null?p.id():"Bitwig "+p.bitwig()+" · "+osName(p);
        FlatButton github=new FlatButton("Open on GitHub");github.addActionListener(x->openLink(AppText.MAPS));
        if(p.directory()==null){
            PatchbayReleases.MapAsset a=releaseInfo.map(p.targetKey());
            FlatButton get=new FlatButton("Import");get.setEnabled(a!=null&&!mapDownloading);
            get.addActionListener(x->importFromGitHub(a));
            return new JComponent[]{barText(title,"Map version "+p.version()+" · on GitHub"+(a==null||a.size()<=0?"":" · "+megabytes(a.size()))),row(get,github)};
        }
        PatchbayReleases.MapAsset newer=newerMap(p);
        String detail=p.problem()!=null?"Can't be used: "+p.problem():"Map "+p.id()+" · version "+p.version()+(p==st.maps.inUse()?" · in use":"")
            +(newer==null?"":" · version "+newer.version()+" on GitHub");
        FlatButton open=new FlatButton("Open Folder");open.addActionListener(x->openFolder(p.directory()));
        List<Component> controls=new ArrayList<>();
        if(newer!=null){FlatButton up=new FlatButton("Update");up.setEnabled(!mapDownloading);up.addActionListener(x->importFromGitHub(newer));controls.add(up);}
        if(p!=st.maps.inUse()){FlatButton rm=new FlatButton("Remove");rm.addActionListener(x->removeMap(p));controls.add(rm);}
        controls.add(open);
        return new JComponent[]{barText(title,detail),row(controls.toArray(new Component[0]))};
    }
    private JComponent[] issueBar(){
        PackageInventory.Issue i=selectedIssue();
        if(i==null)return null;
        List<Component> controls=new ArrayList<>();
        BmlTools.Problem problem=st.toolProblems.stream().filter(p->p.issue().equals(i)).findFirst().orElse(null);
        if(problem!=null){
            FlatButton df=new FlatButton("Device folders…");df.addActionListener(x->deviceFolders());controls.add(df);
            BmlTools.Tool tool=BmlTools.ALL.stream().filter(t->t.name().equals(problem.toolName())).findFirst().orElse(null);
            if(tool!=null&&tool.resolveLabel()!=null){
                FlatButton fix=new FlatButton(tool.resolveLabel());
                fix.addActionListener(x->{
                    try{tool.resolve(service.paths().mods,problem);setStatus("Removed "+problem.subject()+"; used from the next Load.");}
                    catch(IOException ex){setStatus("The folder list couldn't be saved: "+ex.getMessage());}
                    runToolChecks(null);
                });
                controls.add(fix);
            }
        }
        if("BITWIG_NOT_FOUND".equals(i.code())){FlatButton s=new FlatButton("Open Settings");s.addActionListener(x->activate(Page.SETTINGS));controls.add(s);}
        Path where=issueLocation(i);
        boolean openable=where!=null&&problem==null;
        if(openable){FlatButton open=new FlatButton("Open Location");open.addActionListener(x->openFolder(where));controls.add(open);}
        // The path is left out when Open Location goes there.
        String detail=severity(i)+"  ·  "+packageName(i)+"  ·  "+i.remedy()+"  ·  "+i.code()+(openable?"":"  ·  "+i.packagePath());
        JPanel text=new JPanel();text.setOpaque(false);text.setLayout(new BoxLayout(text,BoxLayout.Y_AXIS));
        ClampedText t=opening(i.message(),semibold(15),TEXT,barExpanded),d=opening(detail,ui(12),MUTED,barExpanded);
        t.setAlignmentX(0);d.setAlignmentX(0);
        text.add(t);text.add(Box.createVerticalStrut(3));text.add(d);
        text.setMinimumSize(new Dimension(80,0));
        return new JComponent[]{text,controls.isEmpty()?null:row(controls.toArray(new Component[0]))};
    }
    private JComponent[] sessionBar(){
        SessionArchive a=selectedSessionArchive();
        if(a==null)return null;
        boolean closed=a.terminal()&&!a.processConfirmedAlive();
        int mods=a.modIds.isBlank()?0:a.modIds.split(",").length;
        String detail=sessionStatus(a)+"  ·  "+ran(a)+"  ·  "+(a.debug?"Debug":"Normal")+"  ·  "+mods+(mods==1?" mod":" mods")
            +(a.pid()>0?"  ·  PID "+a.pid():"")+"  ·  "+a.id;
        FlatButton log=new FlatButton("View Log"),open=new FlatButton("Open Folder"),zip=new FlatButton("ZIP Session"),del=new FlatButton("Delete Session",Kind.DANGER);
        log.addActionListener(x->viewLog(a));
        open.addActionListener(x->{try{openFolder(SessionArchive.locate(service.paths(),a.id));}catch(IOException ex){setStatus(ex.getMessage());}});
        zip.addActionListener(x->zipSession(a));del.addActionListener(x->deleteSession(a));
        zip.setEnabled(closed&&!busy);del.setEnabled(closed&&!busy);
        return new JComponent[]{barText(SESSION_DATE.format(a.created),detail),row(log,open,zip,del)};
    }

    private void buildErrorStrip(){
        errorStrip.setBackground(FAULT_BG);
        errorStrip.setBorder(new CompoundBorder(new MatteBorder(1,0,0,0,FAULT),new EmptyBorder(0,14,0,14)));
        JLabel badge=new JLabel("ERROR"){
            @Override protected void paintComponent(Graphics gr){
                Graphics2D g=(Graphics2D)gr.create();g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(FAULT);g.fillRoundRect(0,(getHeight()-18)/2,getWidth(),18,4,4);g.dispose();super.paintComponent(gr);
            }
        };
        badge.setFont(caps(11));badge.setForeground(FAULT_INK);badge.setBorder(new EmptyBorder(0,7,0,7));
        badge.setHorizontalAlignment(SwingConstants.CENTER);
        showInErrors.addActionListener(e->{if(!st.blockers.isEmpty()){closeReader();showIssue(st.blockers.get(0));}});
        stripBadge=badge;
        // A click (not on Show in Errors) shows the whole message and fix, or closes them again, as the bar does.
        errorStrip.addMouseListener(new MouseAdapter(){
            @Override public void mouseClicked(MouseEvent e){if(SwingUtilities.isLeftMouseButton(e)){stripExpanded=!stripExpanded;stripShown=null;updateErrorStrip();}}
        });
        errorStrip.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        JPanel right=row(showInErrors);right.setBorder(new EmptyBorder(0,12,0,0));
        errorStrip.add(right,BorderLayout.EAST);
        errorStrip.setVisible(false);
    }
    private JLabel stripBadge;
    /** The strip shows its whole text (clicked open); another first error or another page closes it. */
    private boolean stripExpanded;
    private String stripShown,stripBase;
    /** The strip leads to the Errors page, so it isn't shown there: the page's own detail has the entry. */
    private void updateErrorStrip(){
        if(st.blockers.isEmpty()||page==Page.ERRORS){errorStrip.setVisible(false);stripExpanded=false;stripShown=null;return;}
        PackageInventory.Issue first=st.blockers.get(0);
        String message=first.message()+(st.blockers.size()>1?"  (+"+(st.blockers.size()-1)+" more)":"");
        String base=page+"|"+message+"|"+first.remedy();
        if(stripBase!=null&&!base.equals(stripBase))stripExpanded=false;
        stripBase=base;
        String signature=base+(stripExpanded?"|open":"");
        if(signature.equals(stripShown)&&errorStrip.isVisible())return;
        stripShown=signature;
        Component centre=((BorderLayout)errorStrip.getLayout()).getLayoutComponent(BorderLayout.CENTER);
        if(centre!=null)errorStrip.remove(centre);
        JPanel text=new JPanel();text.setOpaque(false);
        if(stripExpanded){
            text.setLayout(new BoxLayout(text,BoxLayout.Y_AXIS));text.setBorder(new EmptyBorder(9,0,9,0));
            JPanel head=new JPanel();head.setOpaque(false);head.setLayout(new BoxLayout(head,BoxLayout.X_AXIS));
            ClampedText m=opening(message,ui(13),TEXT,true);
            head.add(stripBadge);head.add(Box.createHorizontalStrut(12));head.add(m);
            ClampedText f=opening(first.remedy(),ui(13),MUTED,true);
            JPanel fix=new JPanel(new BorderLayout());fix.setOpaque(false);
            fix.setBorder(new EmptyBorder(3,stripBadge.getPreferredSize().width+12,0,0));fix.add(f);
            head.setAlignmentX(0);fix.setAlignmentX(0);
            text.add(head);text.add(fix);
            errorStrip.setPreferredSize(null);errorStrip.setMaximumSize(new Dimension(Integer.MAX_VALUE,Integer.MAX_VALUE));
        }else{
            text.setLayout(new BoxLayout(text,BoxLayout.X_AXIS));
            stripText.setText(message);stripFix.setText(first.remedy());
            text.add(stripBadge);text.add(Box.createHorizontalStrut(12));text.add(stripText);text.add(Box.createHorizontalStrut(12));text.add(stripFix);
            errorStrip.setPreferredSize(new Dimension(10,42));errorStrip.setMaximumSize(new Dimension(Integer.MAX_VALUE,42));
        }
        text.setMinimumSize(new Dimension(80,0));
        errorStrip.add(text,BorderLayout.CENTER);
        errorStrip.setVisible(true);errorStrip.revalidate();errorStrip.repaint();
    }

    // =====================================================================================
    // Device folders
    // =====================================================================================
    /** Device folders… (the Devices page, a folder problem on Errors): Settings, at its Device folders. */
    private void deviceFolders(){
        scrollToFolders=true;closeReader();activate(Page.SETTINGS);
    }

    // =====================================================================================
    // Footer, Load, Stop / Quit and the running session
    // =====================================================================================
    private JComponent buildFooter(){
        JPanel f=new JPanel(new BorderLayout());f.setBackground(TITLE);
        f.setBorder(new CompoundBorder(new MatteBorder(1,0,0,0,SHADOW),new EmptyBorder(0,14,0,10)));
        f.setPreferredSize(new Dimension(10,46));f.setMaximumSize(new Dimension(Integer.MAX_VALUE,46));
        prepareBar.setVisible(false);
        f.add(row(statusDot,status,prepareBar),BorderLayout.CENTER);
        f.add(row(debugMode,stop,load),BorderLayout.EAST);
        load.addActionListener(e->startLaunch());
        stop.addActionListener(e->stopQuit());
        debugMode.setSelected(false);
        return f;
    }
    private void updateControls(){
        boolean launchable=service.platform().launchSupported();
        load.setCount((int)modEntries().stream().filter(e->e.loadable()&&ticked(e)).count());
        load.setEnabled(loaded&&!busy&&!sessionRunning&&!launchCheckRunning&&st.blockers.isEmpty()&&launchable);
        stop.setEnabled(!busy&&sessionRunning);
        // The filled button is the next thing to do: Stop / Quit while Bitwig runs, Load otherwise.
        // The keyboard follows it when the other one just went disabled under it.
        boolean wasStop=stop.isPrimary();
        stop.setPrimary(sessionRunning);load.setPrimary(!sessionRunning);
        if(wasStop!=sessionRunning){
            if(sessionRunning&&load.isFocusOwner()&&stop.isEnabled())stop.requestFocusInWindow();
            else if(!sessionRunning&&stop.isFocusOwner()&&load.isEnabled())load.requestFocusInWindow();
        }
        boolean showDebugBox=!service.config().hideDebugMode();
        debugMode.setVisible(showDebugBox);debugMode.setEnabled(!busy&&!sessionRunning);
        if(!showDebugBox)debugMode.setSelected(false);
        refresh.setEnabled(!busy);addMod.setEnabled(!busy&&loaded);modsTable.getTableHeader().repaint();
        modLink.setEnabled(!busy&&loaded);
        for(FlatButton b:List.of(checkAll,devicesCheckAll,sourcesCheckAll)){b.setEnabled(!sourcesRefreshing);b.setText(sourcesRefreshing&&!checking.isEmpty()?"Checking…":"Check All");}
        modsUpdateAll.setEnabled(!busy&&loaded);devicesUpdateAll.setEnabled(!busy&&loaded);
        deviceLink.setEnabled(!busy&&loaded);deviceFoldersButton.setEnabled(loaded);
        statusDot.color=!st.blockers.isEmpty()?FAULT:sessionRunning?ACCENT:DIM;statusDot.repaint();
    }
    private void setStatus(String s){status.setText(s);}

    private void startLaunch(){
        if(launchCheckRunning||busy)return;
        launchCheckRunning=true;updateControls();setStatus("Checking…");
        // A folder may have gone since the last check: check again first, without holding up the window.
        runToolChecks(()->{launchCheckRunning=false;updateControls();launchChecked();});
    }
    private void launchChecked(){
        if(!st.blockers.isEmpty()){
            PackageInventory.Issue first=st.blockers.get(0);
            setStatus(readyText());
            PromptDialog.inform(frame,"Load refused",first.message()+" "+first.remedy()+(st.blockers.size()>1?" ("+st.blockers.size()+" errors; see Errors.)":""));
            return;
        }
        // Disabled mods go in unticked: they are never prepared or loaded.
        LinkedHashMap<String,Boolean> selection=st.loadSelection();
        boolean debug=!service.config().hideDebugMode()&&debugMode.isSelected();
        beginPrepareProgress();
        runAsync("Preparing mods",true,()->service.launch(selection,debug,line->{}),s->{
            endPrepareProgress();
            refreshSessionState();
        });
    }
    private void stopQuit(){
        setStatus("Asking Bitwig to close. If it asks to save, answer it in Bitwig.");
        runAsync("Closing Bitwig",false,()->{service.stopAndQuit(line->{});return null;},x->{refreshSessionState();setStatus("Bitwig closed.");});
    }
    /** A Bitwig started or closed from the command line while the window was in the background. */
    private void sessionMaybeChanged(){
        try{
            Optional<SessionInfo> now=service.reconcileCurrentSession();
            if(now.filter(SessionInfo::processAlive).isPresent()!=sessionRunning)applySessionState(now);
        }catch(IOException ignored){}
    }
    private void refreshSessionState(){
        try{applySessionState(service.reconcileCurrentSession());}
        catch(IOException ex){setStatus("The session couldn't be read: "+ex.getMessage());}
    }
    private void applySessionState(Optional<SessionInfo> opt){
        boolean was=sessionRunning;
        runningSession=opt.filter(SessionInfo::processAlive).orElse(null);
        sessionRunning=runningSession!=null;
        if(sessionRunning){
            boolean details=!service.config().hideDebugMode();
            setStatus("Bitwig is running"+(runningSession.traceEnabled?" in Debug Mode":"")
                +(details?" · session "+runningSession.id+" · PID "+runningSession.pid:""));
            watch(runningSession);
        }else{
            clearWatcher();
            if(was){
                String st=opt.map(o->o.status).orElse("");
                setStatus("exited-crashed".equals(st)?"Bitwig crashed or was forced to quit. Its session's log says how."
                    :"exited-unverified".equals(st)?"Bitwig closed; how it closed couldn't be confirmed.":"Bitwig closed.");
            }
            else if(loaded&&!busy)setStatus(readyText());
        }
        readSessions();
        updateControls();
        if(page==Page.SETTINGS)fillSettings();
    }
    private void watch(SessionInfo s){
        String key=s.identityKey();if(key.equals(watchedIdentity))return;
        clearWatcher();watchedIdentity=key;long gen=++watchGeneration;
        ProcessHandle.of(s.pid).ifPresent(ph->ph.onExit().thenRun(()->SwingUtilities.invokeLater(()->{if(gen==watchGeneration)exitSeen(key);})));
        // onExit may be late or missed on some Windows launches: check the identity every 1.5 s too.
        sessionIdentityPoll=new javax.swing.Timer(1500,e->{if(gen==watchGeneration)exitSeen(key);});
        sessionIdentityPoll.start();
    }
    private void clearWatcher(){
        if(sessionIdentityPoll!=null){sessionIdentityPoll.stop();sessionIdentityPoll=null;}
        watchedIdentity="";watchGeneration++;
    }
    private void exitSeen(String key){
        if(busy){sessionRefreshPending=true;return;}
        try{
            Optional<SessionInfo> now=service.reconcileCurrentSession();
            if(now.isEmpty()||!key.equals(now.get().identityKey())||now.get().processAlive())return;
            applySessionState(now);
        }catch(Exception ex){setStatus("Bitwig's exit couldn't be recorded: "+ex.getMessage());}
    }

    /** Runs work off the event thread with the window busy. A failure is said in the status line,
     *  or in a dialog when it must be read ({@code mustRead}: Bitwig failing to start, a delete). */
    private <T> void runAsync(String what,boolean mustRead,Callable<T> work,Consumer<T> after){
        if(busy)return;
        busy=true;updateControls();setStatus(what+"…");
        new SwingWorker<T,Void>(){
            @Override protected T doInBackground() throws Exception {return work.call();}
            @Override protected void done(){
                busy=false;updateControls();
                try{after.accept(get());}
                catch(Exception ex){
                    endPrepareProgress();
                    String message=String.valueOf(cause(ex).getMessage());
                    setStatus(what+" failed: "+message);
                    if(mustRead)PromptDialog.inform(frame,what.startsWith("Preparing")?"Bitwig couldn't be started":what+" failed",message);
                }
                if(sessionRefreshPending){sessionRefreshPending=false;String k=watchedIdentity;SwingUtilities.invokeLater(()->exitSeen(k));}
                updateSelectionBar();
            }
        }.execute();
    }
    private static Throwable cause(Throwable t){return t.getCause()==null?t:t.getCause();}

    private void beginPrepareProgress(){
        try{Files.deleteIfExists(service.paths().stateDir.resolve(PrepareProgress.PROGRESS_FILE));}catch(IOException ignored){}
        prepareBar.setFraction(0);prepareBar.setVisible(true);
        if(prepareProgressPoll!=null)prepareProgressPoll.stop();
        prepareProgressPoll=new javax.swing.Timer(200,e->{
            if(!busy){endPrepareProgress();return;}
            PrepareProgress.Snapshot p=PrepareProgress.read(service.paths().stateDir);
            if(p==null)return;
            prepareBar.setFraction(p.fraction());
            if(!p.state().equals("running")){setStatus("Mods ready · starting Bitwig…");return;}
            StringBuilder t=new StringBuilder(p.label());
            if(p.modsTotal()>0)t.append(" · ").append(p.modsDone()).append(" of ").append(p.modsTotal()).append(" mods prepared");
            if(p.remainingMs()>=0)t.append(" · ").append(remainingText(p.remainingMs()));
            setStatus(t.toString());
        });
        prepareProgressPoll.start();
    }
    private void endPrepareProgress(){
        if(prepareProgressPoll!=null){prepareProgressPoll.stop();prepareProgressPoll=null;}
        prepareBar.setVisible(false);
    }
    static String remainingText(long ms){
        long s=(ms+999)/1000;
        if(s<60)return "about "+Math.max(5,(s+4)/5*5)+" s left";
        return "about "+(s+30)/60+" min left";
    }

    // =====================================================================================
    // Small pieces
    // =====================================================================================
    private void openFolder(Path folder){
        new SwingWorker<Void,Void>(){
            @Override protected Void doInBackground() throws Exception {service.platform().openFolder(folder);return null;}
            @Override protected void done(){try{get();}catch(Exception ex){setStatus("The folder couldn't be opened: "+cause(ex).getMessage());}}
        }.execute();
    }
    private void openLink(String url){
        try{
            URI u=URI.create(url);
            if(!PromptDialog.confirm(frame,"Open this link?",u.toString(),"It opens in your web browser.","Open Link"))return;
            if(!Desktop.isDesktopSupported()||!Desktop.getDesktop().isSupported(Desktop.Action.BROWSE))throw new IOException("This system can't open web pages from Java.");
            Desktop.getDesktop().browse(u);
        }catch(Exception ex){setStatus("The link couldn't be opened: "+ex.getMessage());}
    }

    /** The footer's status dot. */
    private static final class StatusDot extends JComponent implements PatchbayStyle.Tinted {
        Color color=DIM;
        @Override public void recolour(java.util.function.UnaryOperator<Color> map){color=map.apply(color);}
        StatusDot(){setPreferredSize(new Dimension(7,7));setMaximumSize(new Dimension(7,7));setMinimumSize(new Dimension(7,7));}
        @Override protected void paintComponent(Graphics gr){
            Graphics2D g=(Graphics2D)gr.create();g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(PatchbayStyle.readable(color,PatchbayStyle.backdrop(this),PatchbayStyle.ICON_MIN));g.fillOval(0,0,7,7);g.dispose();
        }
    }
    private static final class DotIcon implements Icon,PatchbayStyle.Tinted {
        private Color color;private final int size;
        @Override public void recolour(java.util.function.UnaryOperator<Color> map){color=map.apply(color);}
        DotIcon(Color color,int size){this.color=color;this.size=size;}
        public int getIconWidth(){return size;}public int getIconHeight(){return size;}
        public void paintIcon(Component c,Graphics gr,int x,int y){
            Graphics2D g=(Graphics2D)gr.create();g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(color);g.fillOval(x,y,size,size);g.dispose();
        }
    }
    /** Preparation progress in the footer: the control grey, filled in the accent. */
    private static final class PrepareBar extends JComponent {
        private double fraction;
        PrepareBar(){setPreferredSize(new Dimension(160,4));setMaximumSize(new Dimension(160,4));}
        void setFraction(double f){double n=Math.max(0,Math.min(1,f));if(n!=fraction){fraction=n;repaint();}}
        @Override protected void paintComponent(Graphics g){
            g.setColor(CONTROL);g.fillRect(0,0,getWidth(),getHeight());
            g.setColor(ACCENT);g.fillRect(0,0,(int)Math.round(getWidth()*fraction),getHeight());
        }
    }

    /** Windows: the dark title bar, through {@link DarkTitleBar} (Java 22+) by reflection; nothing
     *  happens on another platform, an older Java or any failure. macOS gets its dark appearance from
     *  the root pane's property; Linux follows the desktop. */
    private static void darkTitleBar(JFrame frame,String uniqueTitle){
        frame.getRootPane().putClientProperty("apple.awt.windowAppearance",PatchbayStyle.light()?"NSAppearanceNameAqua":"NSAppearanceNameDarkAqua");
        if(!BmlPaths.WINDOWS)return;
        try{
            Class.forName("patchbay.loader.DarkTitleBar").getDeclaredMethod("apply",String.class,boolean.class).invoke(null,uniqueTitle,!PatchbayStyle.light());
        }catch(Throwable unavailable){
            // The normal title bar stays.
        }
    }
}
