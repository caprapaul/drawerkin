# Drawerkin user guide

Drawerkin is an Android home screen you build yourself. Instead of one fixed grid of icons, you have **drawers**: screens that hold apps, widgets, app boxes and folders wherever you put them. Home is the drawer you start on, and each drawer leads to others with swipes or other gestures that you choose.

To use it, set it as your default home app:

1. Press the Home button. Android asks which home app to use.
2. Pick **Drawerkin** and choose to use it always.

If Android doesn't ask, open the Android Settings app, go to **Apps** > **Default apps** and set **Home app** to Drawerkin. (The exact wording depends on your phone.)

This guide covers what you do on the home screen and in the drawers, searching, the private space and work apps, and the launcher's own **Settings** app. Settings pages are reached with a long-press on an empty spot (see [The empty-spot menu](#the-empty-spot-menu)) or by opening **Launcher settings** like any app (see [Opening Settings](#opening-settings)).

## Contents

- [Home and drawers](#home-and-drawers)
- [Gestures](#gestures)
- [App boxes](#app-boxes)
- [Folders](#folders)
- [Groups](#groups)
- [Apps and items](#apps-and-items)
- [Search](#search)
- [Private space and work apps](#private-space-and-work-apps)
- [Settings](#settings)

## Home and drawers

<img src="screenshots/home.png" width="270" alt="The Home drawer with an app box titled Everyday, a Media folder and an app">

**Home** is the first thing you see when you press the Home button. It is a drawer like any other, with one difference: it can never be deleted. The **Apps** drawer is another drawer: a search bar and the **All apps** list of every installed app. Your phone starts with both, and you can add more.

<img src="screenshots/drawer.png" width="270" alt="The Apps drawer with a Search apps bar above the list of apps">

### Swiping between drawers

Each drawer decides which gesture leads to which other drawer. By default, swiping up on Home opens Apps. While your finger is down, the next drawer follows it. Let go after dragging about a third of the way, or flick, and the drawer finishes sliding in; otherwise it springs back.

Back, the Home button, and starting an app all return you to Home. To change which gesture opens which drawer, see [Gestures](#gestures).

### The empty-spot menu

Press and hold an empty spot on Home or on any drawer. A menu opens with:

- **Edit layout**: move and resize what is on this drawer ([Edit layout mode](#edit-layout-mode)).
- **Drawer settings**: the settings page of this drawer.
- **Launcher settings**: the launcher's Settings list.

### The Settings list and the drawer pages

**Launcher settings** opens **Settings**, a list of pages: **Drawers**, **App boxes**, **Groups**, **Search**, **Theme** and **Backup** (see [Settings](#settings)). The Drawers page lists your drawers, each with a small preview; Home is marked with a house icon, and a drawer that no gesture opens is marked with an info icon. Tap a drawer to open its page.

A drawer's page holds, from the top:

- **Name**: rename the drawer.
- **Gestures**: see [Gestures](#gestures).
- **Background**: **Theme**, **Wallpaper**, **Dimmed** wallpaper, or a **Colour** you pick from a row of swatches.
- **App grid**: **Icon size** (**Small**, **Medium**, **Large**) and **Show labels** (app names under the icons).
- **Items**: what the drawer holds, with **Edit layout** as the first row, and **Add item** buttons.
- **Delete drawer** (not on Home, which shows "Home is always the home screen and can't be deleted.").

### Adding a drawer

1. Open **Launcher settings** > **Drawers**.
2. Tap **Add drawer**. It is named like "Drawer 3" until you rename it.
3. Open it and give it a name.
4. Open another drawer's page and set one of its gestures to open the new drawer. Until you do, the page says "No gesture opens this drawer yet. Pick it under another drawer's gestures."

Drawers have no fixed order: the order you reach them in is whatever your gestures say.

### Deleting a drawer

1. Open the drawer's page (**Launcher settings** > **Drawers** > the drawer, or **Drawer settings** in the empty-spot menu).
2. Tap **Delete drawer** and confirm with **Delete**. Home can't be deleted.

### Edit layout mode

Edit layout mode lets you arrange a drawer.

1. Press and hold an empty spot and choose **Edit layout**. (The first row on the drawer's page, **Edit layout** with "Move and resize items", opens it too.)
2. A bar at the top shows the drawer's name and "Editing layout", with **Add widget** and **Done**. If some items no longer fit, it says how many ("2 items don't fit").
3. Items sit on a grid of cells. Press and hold an item, then drag it to another cell. Items in its way move aside.
4. To resize a widget, a search bar, an app box or the All apps list, drag its handles ("Width of …", "Height of …"). Widgets show their size in columns and rows.
5. Press and hold an item without dragging for its menu (some entries only appear where they make sense): its settings (for example **App box settings**), **App info** for an app, **Widget settings** and **Appearance** for a widget, and **Remove**.
6. Tap **Done**.

On a drawer with a search bar the editor offers two layouts, **Normal** and **Searching** (the drawer while you type). Searching is covered in [Search](#search).

### The grid

Everything on a drawer sits on that drawer's grid. New apps and widgets go in the first free cell. When a drawer is full, the launcher says "No room on" that drawer.

### Moving things without edit mode

You don't need Edit layout mode for apps:

- Press and hold an app on a drawer and drag it to another cell to move it.
- Drag an app out of the All apps list and drop it on another drawer to pin it where you drop it.
- Hold a dragged app at a screen edge for a moment: the drawer your gesture for that side opens slides in (at the bottom edge, the drawer a swipe up opens), so you can drop the app there.

## Gestures

Every drawer has its own gestures. Open **Launcher settings** > **Drawers** > the drawer, and find **Gestures**.

At the top, three tabs choose the kind of swipe: **One finger**, **Two fingers** and **Swipe twice**. A small dot on a tab means something is set on it. Under the tabs, a cross shows your drawer in the middle with a picker for each direction: **Up**, **Down**, **Left**, **Right**, captioned "Swipe on *the drawer* to go to".

Each picker can be set to:

- **Nothing**
- another drawer (opens that drawer)
- **Notifications**: opens the notification shade
- **Quick settings**: opens the shade fully expanded
- **Open an app…**: starts the app you choose

Below the cross:

- **Pinch in** and **Pinch out**: two fingers together, or apart, on an empty spot of the drawer. Each can be set to the same choices.
- **Double-tap**: two taps on an empty spot of the drawer. It can run **Notifications**, **Quick settings** or **Open an app…**, or **Nothing**. Taps on apps and widgets stay instant.
- **Search tap** (only on a drawer that has a search bar): **Stay here**, or open another drawer that holds search.

Details:

- **Two fingers**: swipe with two fingers in a direction. It acts when the first finger lifts. If a third finger comes down, or the two fingers began on a widget, it does nothing.
- **Swipe twice** swipes the same direction twice in a row. It is only offered in a direction where the one-finger swipe does nothing; otherwise the picker says "Used by swipe up" (or the direction it is).
- A drawer reached by a gesture slides in the same direction; a drawer reached by pinching slides up.
- If Android doesn't let the launcher open the shade, it says "Couldn't open the notification shade".
- An app that has been uninstalled shows "App not installed".

## App boxes

<img src="screenshots/app-box.png" width="270" alt="An app box titled Everyday with the menu Edit layout and App box settings open on it">

An app box is a card of apps that you place on a drawer like a widget. All apps is the built-in box (it can't be deleted); you can make more.

### Creating a box

1. Open **Launcher settings** > **App boxes** and tap **New app box**.
2. Type a name, pick the kind (**List**, **Free grid** or **Folder**) and tap **Create**.

You can also create one while adding to a drawer: on a drawer's page, tap **App box…** under **Add item**, then **New app box**. The new box is placed on that drawer and its page opens.

The kinds:

- **List**: shows the apps of one or more groups, sorted for you. See [Groups](#groups).
- **Free grid**: you choose the apps and where each sits.
- **Folder**: see [Folders](#folders).

### Filling a box

Open the box from **App boxes** (or press and hold its empty space and choose **App box settings**).

- A **List** has **Shows**: the groups it lists (**Personal**, **Work**, your own, **Hidden**). With **Show as tabs** on, it has one tab per group instead of one list; **Tab order** sets the order.
- A **Free grid** shows the apps of one **Group**. Pick the group (or make one with **New group…**); add apps to that group from its page under **Groups**, or from an app's **Groups…** menu. To rearrange the apps, press and hold one in the box and drag it to a cell; dropping on another app swaps the two.

### Look and layout

- **Look**: **Card**, **Translucent card** or **Bare** (a folder has its own looks, see [Folders](#folders)).
- **Show title** puts a title line above the apps. **Title** sets its text; empty shows the box's name.
- **Columns**: **Auto** or a number of columns.
- **Scroll direction**: **Vertical**, **Horizontal**, or **Auto**, which scrolls a box that is wider than tall sideways.
- **Scrolling** ("How the list stops when you scroll it"): **Pages**, **Rows** or **Free**.

So the same box can be a vertical list, a row you flick sideways, or pages.

### Docking

A docked box sits fixed at the top or bottom of the screen and stays still while drawers slide under it; drawers leave room for it.

1. Open the box's page and find **Docking** (not offered for a folder).
2. Choose **Top** or **Bottom** (**Off** undocks it).
3. Switch on **Show on** each drawer where it should appear.
4. To change a docked box's height, open Edit layout mode and drag its edge.

On the App boxes page a docked box is listed as "(docked)".

### Putting a box on a drawer

1. On the box's page, tap **Add to drawer…** and tick a drawer (it lists where the box is now under **On**; a box on no drawer says "Not on a drawer yet"),
2. or on a drawer's page, under **Add item**, tap **App box…** and pick one.

If every box is already on this drawer or docked, the picker says "Every app box is on this drawer or docked."

### Deleting a box

Open the box's page, tap **Delete** followed by the box's name, and confirm with **Delete**. A box's own group goes too ("Its group … goes too"). The built-in box can't be deleted. To only take a box off one drawer, long-press it in Edit layout mode and choose **Remove**.

## Folders

<img src="screenshots/folder.png" width="270" alt="A folder named Media open on Home, showing Gallery, Camera and Files">

A folder is an item on a drawer that holds several apps.

### Making a folder

Press and hold an app, drag it onto the middle of another app on a drawer and let go. A folder named **Folder** appears there, holding both. Rename it in **Launcher settings** > **App boxes** (the **Name** field).

### Adding to a folder

- Drag an app or shortcut onto the folder's cell, or into its open popup.
- Drag a pinned app onto a folder the same way. A pinned app is taken off the drawer it came from.
- You can also drag an app straight from an All apps list.
- Items from Personal, Work, Private space or dynamic groups can't be dropped into a folder that shows them.

### Using a folder

Tap the folder. A popup shows its name over its apps; tap an app to start it. Tap outside the popup or press Back to close it. An empty folder says "Drag apps here to add them". Inside the popup you can:

- press and hold an app and drag it to another place to reorder it,
- drag it out onto the drawer to take it out of the folder (this only removes it from folders on your own group or Hidden; on a folder of Personal, Work, Private space or a dynamic group it just places a copy),
- press and hold it for its menu, where **Remove from** *the folder* takes it out.

### Folder looks and settings

On the folder's page under **App boxes**:

- **Icon of**: how the folder cell looks: **2x2 preview**, **Stacked** or **App icon** (one member's icon).
- **Group**: the group whose apps it shows: **Own group**, another group, **New group…** or **No group**. A folder made by dropping an app on another starts with its own group.
- **Icon size** and **Show labels** for the items in its popup, and **Delete**.

## Groups

A group is a named set of apps that app boxes and folders can show. Open **Launcher settings** > **Groups**.

The page lists:

- **Personal** and **Work**: fill themselves from your profiles.
- **Private space**, when your phone has one.
- Your own groups.
- **Hidden**: always last. You can rename it but not delete it.

### Making a group

1. Tap **New group**.
2. Type a name and pick **Manual** or **Dynamic**, then **Save**.
3. A manual group: open it and tick apps from the searchable list.

You can also add an app to a group from its long-press menu: **Groups…**. If you have none, the dialog points to Settings > Groups.

### Dynamic groups

A dynamic group fills itself. On its page:

- **Up to**: how many apps (**Fewer apps** / **More apps**).
- **Pick**: which apps get in; **Show**: the order they are shown in. The choices are **Recently used**, **Least recently used**, **Newest installed**, **Oldest installed**, **Most used**, **Least used**, **Name A to Z** and **Name Z to A**.
- **From**: the groups it takes apps from.
- Usage counts only apps opened from the launcher until you tap **Grant usage access**; with it on it "Counts every app you open".

A List app box shows a dynamic group as a section above the A to Z list.

### The Hidden group

Apps in **Hidden** show only in lists that show Hidden, where they carry a **Hidden** badge. To hide an app, long-press it, choose **Groups…** and tick **Hidden**. An empty Hidden list says "No hidden apps".

### Renaming and deleting

Open a group to **Rename** it or delete it (it asks to confirm with **Delete**). The built-in groups (Personal, Work, Private space and Hidden) can be renamed but not deleted.

## Apps and items

### The app menu

Press and hold an app. The menu shows:

- The app's own shortcuts at the top, with icons.
- **Add to…**: tick the drawers to pin the app to ("Tap a drawer to add *the app* to it, or take it away."). Home is first.
- **Remove from** *this drawer* when you opened the menu on a drawer where the app is pinned.
- **Groups…**: tick the groups, including **Hidden**.
- **App info**: Android's page for the app.
- **Uninstall**: not offered for system apps or the launcher itself.

Press and drag instead of releasing to move the app ([Moving things without edit mode](#moving-things-without-edit-mode)).

### Pinned shortcuts

Other apps can offer shortcuts to a site, contact or route (for example Chrome's "Add to Home screen"). When one does, the launcher opens a dialog: **Add to** a drawer, then **Add** (or **Cancel**). It confirms with "Added to" that drawer, or "Couldn't add it". A pinned shortcut behaves like an app: tap to run it; press and hold for **Groups…** and **Remove from** that drawer. A shortcut whose app is gone is faded and says "This shortcut isn't available".

### Item look

Widgets, the search bar and app boxes share the same look settings. For a widget, press and hold it in edit mode and choose **Appearance**; for an app box, see [Look and layout](#look-and-layout):

- **Look**: **Card**, **Translucent card** or **Bare**.
- **Show title**: the name above it ("The name above it").
- **Snap to items**: for lists, "Stop on a whole item instead of anywhere".
- **Scroll direction**: **Vertical**, **Horizontal** or **Auto**.

### Widgets

Adding one:

1. Press and hold an empty spot, choose **Edit layout** and tap **Add widget**. (Or **Drawer settings** > **Add item** > **Widget…**.)
2. The **Widgets** picker lists them grouped by app, with a preview and size in rows and columns. The launcher's own items come first. Type in **Search widgets** to filter.
3. Tap a widget. Android may ask permission to bind it, and the widget's own setup screen may open.
4. It goes in the first free cell, or you see "No room on" the drawer.

Using one:

- Taps and swipes reach the widget as usual.
- Press and hold a widget for **Widget settings** (its own setup screen), **Appearance**, **Resize** and **Remove**.
- To resize in edit mode drag its handles.
- A widget whose app is gone shows "Widget (unavailable)"; you can remove it.

## Search

<img src="screenshots/search.png" width="270" alt="The Apps drawer while typing c: the search pill with a clear button, a Search with row of round icons and the matching apps Calendar, Camera, Clock and Contacts">

Search is a pill on a drawer. Type in it and the apps in that drawer's lists narrow down to the ones that match. Besides apps, the drawer can offer web searches, a calculator, app shortcuts and Android settings screens. Every drawer with a search bar has its own search engine, targets and look.

### The search pill

The pill shows a search icon and the hint "Search apps". Tap it to type; a **Clear search** button appears at its right while there is text. The keyboard's search key (Enter) acts on what you typed:

1. If you typed a target's keyword followed by a space, it opens that target ([Keyword mode](#keyword-mode)). With nothing after the keyword yet, nothing opens.
2. Otherwise it starts the best matching app. A private app in a locked private space asks to unlock the space instead.
3. If no app matches, it runs the web search with the drawer's search engine.

Starting anything from a search clears the search and closes the keyboard.

To add a pill to a drawer, open its page (**Launcher settings** > **Drawers** > the drawer) and, under **Items**, tap **Search** next to **Add item**. It is greyed out when the drawer already has one. The Apps drawer starts with one, over its **All apps** list. In Edit layout mode, **Add widget** > **Search** does the same. On a drawer's page, **Search tap** can make the pill open another drawer's search instead (see [Gestures](#gestures)): the pill is then only a button, and tapping it opens that drawer with the keyboard up.

### App search and its ranking

Search ignores capital letters and accents, and extra spaces. It matches an app's name, and shows how: the letters you typed are bold in the name. The best matches come first, in this order:

1. The name is exactly what you typed.
2. The name starts with it.
3. A word in the name starts with it ("map" finds "Google Maps").
4. Your letters are the first letters of the name's words, in order ("gm" finds "Google Maps").
5. Your letters are the first letters of later words only.
6. What you typed is somewhere inside the name.
7. A typo: with four letters or more, one wrong, missing or extra letter is allowed (two from eight letters).

Among apps that match equally well, the ones you open most come first (opens in the last 30 days), then the ones you used last, then A to Z. The launcher counts the apps you start from it; if you grant usage access it counts every app you open (see [Permissions](#permissions-the-launcher-may-ask-for)). Apps in a paused work profile and in a locked private space are left out; see [Private space and work apps](#private-space-and-work-apps).

The matches show in the list app boxes of the drawer: the ones on the drawer, or, if the drawer has a search screen, the ones on that screen (see [The search screen](#the-search-screen)). A list shows "No apps match" when nothing matches.

### Before you type

While the search is empty, a list app box can show just some of its groups, as tabs when more than one. On the box's page (under **App boxes**), **Before typing** picks them; **Same apps** keeps the normal list. **Before typing order** sets their order. As soon as you type, the box shows its normal groups, filtered.

### Search with and search targets

The **Search with** item is a row of round icons under the pill. The first is the web search (**Search** *the engine*); the others are the drawer's search targets. Tap one to search the web, or that site, for what you typed. The web search opens in your default browser (the launcher says "No browser found" if there is none). A target opens in the app that handles its address, or in the browser ("No app can open this" if nothing can). Each icon is the app's own icon, with a small magnifier on it.

The built-in targets are YouTube, Maps, Play Store and Wikipedia. You can change them on the Search settings page ([The Search settings page](#the-search-settings-page)).

### Keyword mode

A target can have a keyword. Type it, a space, then your search: "yt cats" searches YouTube for "cats". Only that target's search shows then, the keyword is not part of the search term, and Enter opens it. The built-in keywords are **yt**, **maps**, **play** and **wiki**. Keywords are not case sensitive, and count only when followed by a space. A target that is switched off is skipped.

### Quick results

The **Quick results** item shows lines under the pill, up to 20, that scroll in its place. Each kind can be switched off:

- **Calculator**: type a sum such as "12*7" or "200 + 10%" and a line "= 84" or "= 220" appears. Tap it to copy the answer (Android 13 and later show their own "copied" note; before that the launcher says "Copied" and the answer). It understands `+`, `-` or `−`, `*` or `×`, `/` or `÷`, `^` (power), `%`, brackets and `.` or `,` as the decimal mark. It needs at least one operator, so a plain number is not answered, and shows up to 12 significant digits. A missing `)` at the end is closed for you. `a + b%` and `a - b%` take the percent of `a`. Division by zero and answers too large give no line.
- **App shortcuts**: shortcuts that apps offer, such as "New tab" in a browser, shown when their own name matches what you typed. They need the launcher to be your default home app. Tap one to run it.
- **Settings screens**: Android settings screens, such as Wi-Fi, Bluetooth, Battery, Display or Developer options, matched by their name or a related word. Tap one to open it. A screen that can't be opened says "This settings screen can't be opened".

### The search screen

A drawer with a search pill can have a second layout that it switches to while you type, called **Searching**. Search with and Quick results are on that layout only, so a drawer without one shows no web search or quick results.

1. Press and hold an empty spot on the drawer and choose **Edit layout**.
2. Tap **Searching** at the top (the other choice is **Normal**). The first time, the launcher starts it from the normal layout.
3. Tap **Add item** and pick **Search with**, **Quick results**, an app box, or an item from the normal layout, then place and resize them as in [Edit layout mode](#edit-layout-mode).
4. **Remove search screen** drops the layout again.

Press and hold **Search with** or **Quick results** for **Search with settings** or **Quick results settings**, which open their own pages:

- **Search with: the drawer**: **Row of icons** or **List**. The list shows one line per search ("Search Google for ...") that you tap. Below it, the item look rows (see [Item look](#item-look)).
- **Quick results: the drawer**: switches for **Calculator**, **App shortcuts** and **Settings screens**, a **Shortcut apps** row (**All apps**, or how many are off) that opens a list where you tick the apps whose shortcuts may show (it says "No app shortcuts found..." until the launcher is your default home app), and the item look rows.

If the drawer has no Searching layout, the matches show on the normal layout and Enter works as above.

### When the keyboard is up

On the Searching layout, and on a Normal layout that has a pill, each item has a rule for what it does when the keyboard comes up. In Edit layout mode, press and hold an item and choose **When the keyboard is up: …** to pick one:

- **Move up**: the item keeps its size and is pushed up above the keyboard. Items above it in its columns are pushed up too.
- **Shrink**: the item gets shorter, down to "At least *n* rows" (set with **Fewer rows** and **More rows**), then is pushed up. Only for app boxes, Search with and Quick results.
- **Hide**: the item fades out as the keyboard rises. Not offered for the Search pill.
- **Stay**: the item stays where it is, and the keyboard covers it. It fades if another item is pushed over it.

The Search pill can only **Move up** or **Stay**, since it is what you type into; apps, shortcuts and widgets cannot **Shrink**. Until you pick, the pill and every item above it in its column **Move up** and the rest **Stay**. The **Keyboard** switch in the edit bar previews the keyboard, and an outline shows the area it covers. The launcher remembers how tall your keyboard is, for each screen orientation.

### The Search settings page

Open **Launcher settings** > **Search** (or, in Edit layout mode, press and hold the pill and choose **Search bar settings**). It lists each drawer's search bar with its engine and targets. Tap one for its page. The page of a bar whose search tap opens another drawer's search says so and links to that bar's page. Otherwise it holds:

- **Look**: **Opaque** or **Translucent** (by default follows the drawer's background), **Show search icon**, **Show hint text** ("The "Search apps" text while the bar is empty") and the item look rows.
- **Web search**: **Google**, **DuckDuckGo**, **Bing** or **Custom**. Custom shows a **Search URL**, such as `https://example.com/search?q=%s`: an http or https address with `%s` where the search goes (otherwise "Use an http(s) address with %s where the search goes").
- **Search targets**: one row per target with its keyword (or "No keyword"), a switch, and up and down arrows to reorder. Tap a row to edit its **Name**, **Search URL** and **Keyword (optional)** (letters and digits, up to 10, and not used by another target); **Save** or **Cancel**. Built-in targets can be edited and switched off but not deleted; your own have **Delete**. **Add search target** adds one.
- **Search with** and **Quick results**: the two pages above.
- **Drawer settings**: the drawer's own page.
- **Copy from another search bar**: pick a bar to copy its settings from (when you have more than one).

## Private space and work apps

Android can keep two sets of apps apart from your normal ones: a **private space** (Android 15 and later) and a **work profile** (set up by an employer or an app). The launcher shows them as the groups **Private space** and **Work** (see [Groups](#groups)). Neither appears on a phone that doesn't have it.

### The private space

The private space is a locked area of apps that only shows after you unlock it. The launcher must be your default home app to lock and unlock it. Unlocking asks for the space's own PIN or fingerprint.

- **Unlock** and **Lock** are on the private space's group page (**Launcher settings** > **Groups** > **Private space**), on the app box bar, and on a line above the private apps in a list that shows several groups.
- **Private space settings** (while unlocked) opens Android's own page for the space. It needs Android 16.
- **Hide when locked** (switch on the group page): while the space is locked, its apps are left out of lists and search. Off, they show with a lock badge ("Locked"), and tapping one asks to unlock the space.
- Moving to a drawer that has a private app box, or switching to the **Private space** tab of a list, asks to unlock the space.

### Private app boxes and the app box bar

A private app box is a list app box that shows only **Private space**. A work app box is the same for **Work** (see [App boxes](#app-boxes)). A box like that has a bar at its bottom:

- Private: **Unlock** with a lock icon while it is locked. Unlocked, **Lock** and **Private space settings**.
- Work: **Turn on** while the work apps are paused, else **Pause**.

A list that shows several groups has a line for each in place of the bar.

### Install in private space

Long-press a personal app and choose **Install in private space** to put a copy of the app in the private space (the personal one stays). It is offered while the space is unlocked. The launcher opens the app's page in the store inside the space. If the page can't be opened directly, the launcher copies the app's package name ("Copied … Paste it into … search") for you to paste into the store's search.

The store appears as a tile among the private apps, named **App store** or the store's own name. Where the space has no store, the tile says **No app store**, and so does **Install in private space**: a sheet explains **No app store in your private space**. A store has to be inside the space to install there, and the launcher can't put one in. The sheet gives the way: look in **Private space settings** for a Google account or Play Store entry, or put a store (such as Aurora Store or F-Droid) into the space from a computer with USB debugging, with the commands to copy. When the app was picked, it leads with the command that puts a copy of that one app into the space. After that, lock and unlock the space and the store shows among the private apps. **Close** dismisses the sheet; the other button opens **Private space settings**, or Android's **Security settings** if the phone has no such page.

### Work profile apps

Work apps are listed under the **Work** group (and the **Work** tab of a list). While the work profile is paused, they are left out and a list says "Work apps are paused" with **Turn on**; when it is on, a line "Work apps" has **Pause**. Pause and turn on from the launcher need it to be your default home app. On the group's page (**Launcher settings** > **Groups** > **Work**):

- **Pause when the phone locks**: work apps pause as the screen turns off. On Android 14 and later the launcher pauses them from a short background service; where Android doesn't allow it, or on older Android, they pause when you next return to the home screen. When this is on, a row shows **Battery: optimised** with **Allow**: that asks Android to let the launcher use the battery without limits ("Battery: unrestricted" once granted), so the pause works from any app and not only from the home screen.
- **Ask for biometrics to turn on** (Android 11 and later): **Turn on** first asks for your fingerprint, face or screen lock. It is meant for a work profile that uses one lock with the phone. It only guards the launcher's button: the Work tile in quick settings and Android Settings can still turn work apps on without asking.

### What needs Android 15 or a work profile

- Private space, its apps, lock and unlock, hide when locked and **Install in private space**: Android 15 and later and a private space. **Private space settings** from the launcher: Android 16 and later.
- Work apps, **Turn on**, **Pause**, **Pause when the phone locks** and **Ask for biometrics to turn on** (Android 11 and later): a work profile. Pausing from the launcher needs Android 9 or later.
- On both: the launcher must be your default home app.

## Settings

<img src="screenshots/settings.png" width="270" alt="The Settings list with Drawers, App boxes, Groups, Search, Theme and Backup">

### Opening Settings

The launcher's settings are an app of their own. Open them in any of these ways:

- Press and hold an empty spot on a drawer and choose **Launcher settings**.
- Open **Launcher settings** like any other app, from the **Apps** drawer or search.
- From a drawer's menu, **Drawer settings** opens that drawer's page; **App box settings**, **Search bar settings**, **Search with settings** and **Quick results settings** open the page of that item.

Back goes up one page. It has its own card in Android's recent apps. The list has one page for each area:

| Page | What it covers |
| --- | --- |
| **Drawers** | [Home and drawers](#home-and-drawers), [Gestures](#gestures), [Edit layout mode](#edit-layout-mode) and [Apps and items](#apps-and-items) |
| **App boxes** | [App boxes](#app-boxes) and [Folders](#folders) |
| **Groups** | [Groups](#groups) and the work and private space rows in [Private space and work apps](#private-space-and-work-apps) |
| **Search** | [The Search settings page](#the-search-settings-page) and [Quick results](#quick-results) |
| **Theme** | [Theme](#theme) |
| **Backup** | [Backup](#backup) |

### Theme

Open **Launcher settings** > **Theme**. Three picture tiles choose the launcher's colours:

- **Light**
- **Dark**
- **Follow system** (light or dark as your phone is)

Below them are two switches, each with a small sample of what it does:

- **System colours (Material You)**: use the colours of your phone's own colour setting, taken from the wallpaper ("Wallpaper & style"), instead of the launcher's own colours. Android 12 and later; off and greyed out before that.
- **Themed icons**: tint app icons with the theme where the app offers a themed icon, shown next to the same icons in their original colours. Android 13 and later.

The theme applies to the launcher and to Settings. A drawer's own **Background** (see [The Settings list and the drawer pages](#the-settings-list-and-the-drawer-pages)) can follow the theme, or use the wallpaper or a colour. There is no separate contrast setting.

### Backup

Open **Launcher settings** > **Backup**. A backup is one file that holds your drawers, apps, widgets, groups and theme.

- **Export settings** ("Save drawers, apps, widgets, groups and theme to a file"): Android asks where to save it. The file is named `drawerkin-settings-` and the date, ending in `.json`. The launcher says "Settings exported", or "Couldn't save the file".
- **Import settings** ("Replace them with a saved file"): pick a file. Before anything changes, the launcher asks **Replace your layout?**: "Your drawers, pinned apps, widgets, groups and theme are replaced by the ones in the file." Tap **Replace** (or **Cancel**), and it says "Settings imported". If widgets can't come back, the question says how many: they show as unavailable, and you add them again.

A file that isn't a launcher backup says "This file isn't launcher settings"; one from a newer version says "This file is from a newer version of the launcher"; an unreadable one says "Couldn't read the file". Your launch history (what search ranks by) is not part of a backup. Work apps in a backup move to the work profile this phone has.

### Permissions the launcher may ask for

The launcher has no network permission and no access to your contacts, files or location. Web searches open in your browser. It uses these:

- **Default home app**: asked when you press Home (see the start of this guide). Pausing work apps, the private space lock, app shortcuts and the notification shade gestures work only while it is.
- **Usage access** (optional): shown as **Grant usage access** on a dynamic group's page ([Dynamic groups](#dynamic-groups)). It opens Android's own Usage access screen for the launcher. With it, **Most used**, **Recently used** and search ranking count every app you open, not only those you start from the launcher. Work and private apps are not in that history. Without it the launcher still works.
- **Unrestricted battery use** (optional): the **Allow** button of **Pause when the phone locks** on the Work group's page, so pausing works from any app.
- **Biometrics or screen lock** (optional): only with **Ask for biometrics to turn on**, using your phone's own prompt.
- **Notification shade**: lets the **Notifications** and **Quick settings** gestures open the shade. No prompt.
- **Uninstall**: **Uninstall** in an app's menu asks Android to remove it; Android asks you to confirm.
- **Widgets**: Android may ask permission to bind a widget when you add it ([Widgets](#widgets)).
- **Private space**: the launcher lists the private space's apps only as the default home app.
- **Pinned shortcuts**: another app's "Add to Home screen" opens the launcher's own dialog ([Pinned shortcuts](#pinned-shortcuts)).
