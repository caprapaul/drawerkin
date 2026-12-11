# Search

[← User guide](../USER_GUIDE.md)

<img src="../screenshots/search.png" width="270" alt="The Apps drawer while typing c: the search pill with a clear button, a Search with row of round icons and the matching apps Calendar, Camera, Clock and Contacts">

Search is a pill on a drawer. Type in it and the apps in that drawer's lists narrow down to the ones that match. Besides apps, the drawer can offer web searches, a calculator, app shortcuts and Android settings screens. Every drawer with a search bar has its own search engine, targets and look.

## The search pill

The pill shows a search icon and the hint "Search apps". Tap it to type; a **Clear search** button appears at its right while there is text. The keyboard's search key (Enter) acts on what you typed:

1. If you typed a target's keyword followed by a space, it opens that target ([Keyword mode](#keyword-mode)). With nothing after the keyword yet, nothing opens.
2. Otherwise it starts the best matching app. A private app in a locked private space asks to unlock the space instead.
3. If no app matches, it runs the web search with the drawer's search engine.

Starting anything from a search clears the search and closes the keyboard.

To add a pill to a drawer, open its page (**Launcher settings** > **Drawers** > the drawer) and, under **Items**, tap **Search** next to **Add item**. It is greyed out when the drawer already has one. The Apps drawer starts with one, over its **All apps** list. In Edit layout mode, **Add widget** > **Search** does the same. On a drawer's page, **Search tap** can make the pill open another drawer's search instead (see [Gestures](gestures.md)): the pill is then only a button, and tapping it opens that drawer with the keyboard up.

## App search and its ranking

Search ignores capital letters and accents, and extra spaces. It matches an app's name, and shows how: the letters you typed are bold in the name. The best matches come first, in this order:

1. The name is exactly what you typed.
2. The name starts with it.
3. A word in the name starts with it ("map" finds "Google Maps").
4. Your letters are the first letters of the name's words, in order ("gm" finds "Google Maps").
5. Your letters are the first letters of later words only.
6. What you typed is somewhere inside the name.
7. A typo: with four letters or more, one wrong, missing or extra letter is allowed (two from eight letters).

Among apps that match equally well, the ones you open most come first (opens in the last 30 days), then the ones you used last, then A to Z. The launcher counts the apps you start from it; if you grant usage access it counts every app you open (see [Permissions](settings.md#permissions-the-launcher-may-ask-for)). Apps in a paused work profile and in a locked private space are left out; see [Private space and work apps](private-space-and-work-apps.md).

The matches show in the list app boxes of the drawer: the ones on the drawer, or, if the drawer has a search screen, the ones on that screen (see [The search screen](#the-search-screen)). A list shows "No apps match" when nothing matches.

## Before you type

While the search is empty, a list app box can show just some of its groups, as tabs when more than one. On the box's page (under **App boxes**), **Before typing** picks them; **Same apps** keeps the normal list. **Before typing order** sets their order. As soon as you type, the box shows its normal groups, filtered.

## Search with and search targets

The **Search with** item is a row of round icons under the pill. The first is the web search (**Search** *the engine*); the others are the drawer's search targets. Tap one to search the web, or that site, for what you typed. The web search opens in your default browser (the launcher says "No browser found" if there is none). A target opens in the app that handles its address, or in the browser ("No app can open this" if nothing can). Each icon is the app's own icon, with a small magnifier on it.

The built-in targets are YouTube, Maps, Play Store and Wikipedia. You can change them on the Search settings page ([The Search settings page](#the-search-settings-page)).

## Keyword mode

A target can have a keyword. Type it, a space, then your search: "yt cats" searches YouTube for "cats". Only that target's search shows then, the keyword is not part of the search term, and Enter opens it. The built-in keywords are **yt**, **maps**, **play** and **wiki**. Keywords are not case sensitive, and count only when followed by a space. A target that is switched off is skipped.

## Quick results

The **Quick results** item shows lines under the pill, up to 20, that scroll in its place. Each kind can be switched off:

- **Calculator**: type a sum such as "12*7" or "200 + 10%" and a line "= 84" or "= 220" appears. Tap it to copy the answer (Android 13 and later show their own "copied" note; before that the launcher says "Copied" and the answer). It understands `+`, `-` or `−`, `*` or `×`, `/` or `÷`, `^` (power), `%`, brackets and `.` or `,` as the decimal mark. It needs at least one operator, so a plain number is not answered, and shows up to 12 significant digits. A missing `)` at the end is closed for you. `a + b%` and `a - b%` take the percent of `a`. Division by zero and answers too large give no line.
- **App shortcuts**: shortcuts that apps offer, such as "New tab" in a browser, shown when their own name matches what you typed. They need the launcher to be your default home app. Tap one to run it.
- **Settings screens**: Android settings screens, such as Wi-Fi, Bluetooth, Battery, Display or Developer options, matched by their name or a related word. Tap one to open it. A screen that can't be opened says "This settings screen can't be opened".

## The search screen

A drawer with a search pill can have a second layout that it switches to while you type, called **Searching**. Search with and Quick results are on that layout only, so a drawer without one shows no web search or quick results.

1. Press and hold an empty spot on the drawer and choose **Edit layout**.
2. Tap **Searching** at the top (the other choice is **Normal**). The first time, the launcher starts it from the normal layout.
3. Tap **Add item** and pick **Search with**, **Quick results**, an app box, or an item from the normal layout, then place and resize them as in [Edit layout mode](home-and-drawers.md#edit-layout-mode).
4. **Remove search screen** drops the layout again.

Press and hold **Search with** or **Quick results** for **Search with settings** or **Quick results settings**, which open their own pages:

- **Search with: the drawer**: **Row of icons** or **List**. The list shows one line per search ("Search Google for ...") that you tap. Below it, the item look rows (see [Item look](apps-and-items.md#item-look)).
- **Quick results: the drawer**: switches for **Calculator**, **App shortcuts** and **Settings screens**, a **Shortcut apps** row (**All apps**, or how many are off) that opens a list where you tick the apps whose shortcuts may show (it says "No app shortcuts found..." until the launcher is your default home app), and the item look rows.

If the drawer has no Searching layout, the matches show on the normal layout and Enter works as above.

## When the keyboard is up

On the Searching layout, and on a Normal layout that has a pill, each item has a rule for what it does when the keyboard comes up. In Edit layout mode, press and hold an item and choose **When the keyboard is up: …** to pick one:

- **Move up**: the item keeps its size and is pushed up above the keyboard. Items above it in its columns are pushed up too.
- **Shrink**: the item gets shorter, down to "At least *n* rows" (set with **Fewer rows** and **More rows**), then is pushed up. Only for app boxes, Search with and Quick results.
- **Hide**: the item fades out as the keyboard rises. Not offered for the Search pill.
- **Stay**: the item stays where it is, and the keyboard covers it. It fades if another item is pushed over it.

The Search pill can only **Move up** or **Stay**, since it is what you type into; apps, shortcuts and widgets cannot **Shrink**. Until you pick, the pill and every item above it in its column **Move up** and the rest **Stay**. The **Keyboard** switch in the edit bar previews the keyboard, and an outline shows the area it covers. The launcher remembers how tall your keyboard is, for each screen orientation.

## The Search settings page

Open **Launcher settings** > **Search** (or, in Edit layout mode, press and hold the pill and choose **Search bar settings**). It lists each drawer's search bar with its engine and targets. Tap one for its page. The page of a bar whose search tap opens another drawer's search says so and links to that bar's page. Otherwise it holds:

- **Look**: **Opaque** or **Translucent** (by default follows the drawer's background), **Show search icon**, **Show hint text** ("The "Search apps" text while the bar is empty") and the item look rows.
- **Web search**: **Google**, **DuckDuckGo**, **Bing** or **Custom**. Custom shows a **Search URL**, such as `https://example.com/search?q=%s`: an http or https address with `%s` where the search goes (otherwise "Use an http(s) address with %s where the search goes").
- **Search targets**: one row per target with its keyword (or "No keyword"), a switch, and up and down arrows to reorder. Tap a row to edit its **Name**, **Search URL** and **Keyword (optional)** (letters and digits, up to 10, and not used by another target); **Save** or **Cancel**. Built-in targets can be edited and switched off but not deleted; your own have **Delete**. **Add search target** adds one.
- **Search with** and **Quick results**: the two pages above.
- **Drawer settings**: the drawer's own page.
- **Copy from another search bar**: pick a bar to copy its settings from (when you have more than one).

Next: [Private space and work apps](private-space-and-work-apps.md)
