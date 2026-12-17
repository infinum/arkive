(() => {
  'use strict';

  const IS_MAC = /Mac|iPhone|iPad/.test(navigator.platform);
  const MOD_KEY = IS_MAC ? '⌘' : 'Ctrl';

  const FRAMES = [
    { key: 'compact', label: 'Compact', w: 320, h: 640 },
    { key: 'pixel', label: 'Pixel 6', w: 360, h: 720 },
    { key: 'tablet', label: 'Tablet', w: 520, h: 690 },
  ];
  const DENSITY_ORDER = ['ldpi', 'mdpi', 'hdpi', 'xhdpi', 'xxhdpi', 'xxxhdpi'];
  // Pixels per dp of the density buckets the processor emits as variants.
  const DENSITY_SCALE = { ldpi: 0.75, mdpi: 1, hdpi: 1.5, xhdpi: 2, xxhdpi: 3, xxxhdpi: 4 };
  // Compare treats densities within 2% (rounding in the trees' dp sizes) as the same.
  const DENSITY_TOLERANCE = 1.02;
  const UI_MODE_ORDER = ['light', 'dark'];
  const UI_MODE_CATEGORY = 'uiMode';
  const SKIN_CATEGORY = 'skin';
  const PALETTE_LIMIT = 40;
  const ZOOM_MIN = 0.15;
  // A Compare row of full screens at true pixels needs to go further out to fit.
  const COMPARE_ZOOM_MIN = 0.05;
  const ZOOM_MAX = 6;
  const FIT_MARGIN = 96;
  const TOAST_MS = 1900;

  const ICONS = {
    grid: '<svg width="13" height="13" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2"><rect x="3" y="3" width="7" height="7"></rect><rect x="14" y="3" width="7" height="7"></rect><rect x="3" y="14" width="7" height="7"></rect><rect x="14" y="14" width="7" height="7"></rect></svg>',
    gridSm: '<svg width="12" height="12" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.4"><rect x="3" y="3" width="7" height="7"></rect><rect x="14" y="3" width="7" height="7"></rect><rect x="3" y="14" width="7" height="7"></rect><rect x="14" y="14" width="7" height="7"></rect></svg>',
    list: '<svg width="12" height="12" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round"><path d="M4 6h16M4 12h16M4 18h16"></path></svg>',
    copy: '<svg width="13" height="13" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"><rect x="9" y="9" width="12" height="12" rx="2"></rect><path d="M5 15H4a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h9a2 2 0 0 1 2 2v1"></path></svg>',
    external: '<svg width="12" height="12" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"><path d="M14 4h6v6"></path><path d="M20 4l-9 9"></path><path d="M18 14v5a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V7a1 1 0 0 1 1-1h5"></path></svg>',
    compare: '<svg width="9" height="9" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.6"><rect x="3" y="4" width="7" height="16"></rect><rect x="14" y="4" width="7" height="16"></rect></svg>',
    minus: '<svg width="13" height="13" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.6" stroke-linecap="round"><path d="M5 12h14"></path></svg>',
    plus: '<svg width="13" height="13" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.6" stroke-linecap="round"><path d="M12 5v14M5 12h14"></path></svg>',
    search: '<svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="#9A9A9A" stroke-width="2.2" stroke-linecap="round"><circle cx="11" cy="11" r="7"></circle><path d="M20 20l-3.5-3.5"></path></svg>',
    check: '<svg width="13" height="13" viewBox="0 0 24 24" fill="none" stroke="#fff" stroke-width="2.6" stroke-linecap="round" stroke-linejoin="round"><path d="M20 6L9 17l-5-5"></path></svg>',
  };

  let DATA = null;

  const state = {
    route: { kind: 'all' },
    q: '',
    view: 'grid',
    uiMode: 'light',
    skin: null,
    stateKey: 'Base|Default',
    compareCat: null,
    compareScale: 'dp',
    zoom: 1,
    panX: 0,
    panY: 0,
    dims: null,
    fit: null,
    bezel: false,
    frame: 'pixel',
    palette: false,
    pq: '',
    pi: 0,
    inspect: false,
    inspectSel: -1,
    inspectHover: -1,
    inspectTreeOpen: false,
  };

  let canvasEl = null;
  let stageEl = null;
  let compareView = null;
  let toastTimer = null;

  const CLICK_SLOP = 3;
  const treeCache = new Map();
  const componentLookups = new Map();
  let inspectUrl = null;

  const $ = (sel, root) => (root || document).querySelector(sel);

  function esc(value) {
    return String(value == null ? '' : value)
      .replace(/&/g, '&amp;')
      .replace(/</g, '&lt;')
      .replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;');
  }

  // snapshotPath is written module-relative (e.g. "images/foo.png") with the
  // generating OS's separator; the aggregated site nests it under the module dir.
  function snapUrl(moduleName, snapshotPath) {
    const base = String(snapshotPath).split(/[\\/]/).pop();
    return encodeURIComponent(moduleName) + '/images/' + encodeURIComponent(base);
  }

  function groupOf(component) {
    return component.group || 'Ungrouped';
  }

  function plural(count, singular, pluralWord) {
    return count + ' ' + (count === 1 ? singular : pluralWord);
  }

  /* ------------------------------------------------------------- search */

  // Substring match only — used for shared-prefix fields (package, group, tags, module).
  function contains(text, q) {
    const i = (text || '').toLowerCase().indexOf(q);
    if (i < 0) return -1;
    return i === 0 ? 60 : 45 - Math.min(i, 20);
  }

  // Substring first, subsequence fallback — only ever applied to the component name.
  function fuzzyName(text, q) {
    const t = (text || '').toLowerCase();
    const i = t.indexOf(q);
    if (i === 0) return 100;
    if (i > 0) return 80 - Math.min(i, 20);
    let ti = 0;
    let first = -1;
    for (const ch of q) {
      const at = t.indexOf(ch, ti);
      if (at < 0) return -1;
      if (first < 0) first = at;
      ti = at + 1;
    }
    const span = ti - first;
    if (span > q.length + 3) return -1; // reject scattered letter-soup matches
    return 30 - (span - q.length);
  }

  function sortVariants(category, list, skinOrder) {
    const c = category.toLowerCase();
    const out = list.slice();
    if (c === 'density' && out.every((v) => !isNaN(parseFloat(v.variant)))) {
      return out.sort((a, b) => parseFloat(a.variant) - parseFloat(b.variant));
    }
    if (c === 'density') {
      return out.sort((a, b) =>
        DENSITY_ORDER.indexOf(a.variant.toLowerCase()) - DENSITY_ORDER.indexOf(b.variant.toLowerCase()));
    }
    if (c === 'font') {
      return out.sort((a, b) => parseFloat(a.variant) - parseFloat(b.variant));
    }
    if (c === UI_MODE_CATEGORY.toLowerCase()) {
      return out.sort((a, b) =>
        UI_MODE_ORDER.indexOf(a.variant.toLowerCase()) - UI_MODE_ORDER.indexOf(b.variant.toLowerCase()));
    }
    if (c === SKIN_CATEGORY) {
      const order = skinOrder.map(lower);
      return out.sort((a, b) => {
        const [skinA, modeA] = splitSkinVariant(lower(a.variant));
        const [skinB, modeB] = splitSkinVariant(lower(b.variant));
        return order.indexOf(skinA) - order.indexOf(skinB) ||
          UI_MODE_ORDER.indexOf(modeA) - UI_MODE_ORDER.indexOf(modeB);
      });
    }
    return out.sort((a, b) => a.variant.localeCompare(b.variant, undefined, { numeric: true }));
  }

  /* --------------------------------------------------------------- data */

  function allItems() {
    const out = [];
    DATA.modules.forEach((m) => m.items.forEach((it) =>
      out.push({ ...it, module: m.name, designFileKey: m.designFileKey || null })));
    return out;
  }

  function findItem(id) {
    return allItems().find((x) => x.component.id === id) || null;
  }

  // Categories and variant values are parsed from snapshot filenames, and Paparazzi
  // lowercases those: `uiMode` arrives as `uimode`, and skin names lose their capitals
  // (the module's `skins` list keeps them). Compare them case-insensitively.
  function lower(text) {
    return (text || '').toLowerCase();
  }

  function sameKey(a, b) {
    return lower(a) === lower(b);
  }

  // Skin variants are "<skin>-<light|dark>"; skin names are letters and digits only.
  function splitSkinVariant(variant) {
    const at = variant.lastIndexOf('-');
    return [variant.slice(0, at), variant.slice(at + 1)];
  }

  function isDarkState(category, variant) {
    return (sameKey(category, UI_MODE_CATEGORY) && sameKey(variant, 'dark')) ||
      (sameKey(category, SKIN_CATEGORY) && sameKey(splitSkinVariant(variant)[1], 'dark'));
  }

  function darkVariantOf(item) {
    return item.variants.find((v) => isDarkState(v.category, v.variant)) || null;
  }

  // Skin names in declaration order; the first is the module's default skin.
  function skinsOf(moduleName) {
    const mod = DATA.modules.find((m) => m.name === moduleName);
    return (mod && mod.skins) || [];
  }

  // The variant the listings show for the picked skin and light/dark mode, or null for the
  // base snapshot. With several skins every skin (the default included) is recorded as
  // skin_<name>-<mode>; without, light/dark is the uiMode pair. A skin the module doesn't
  // have falls back to its default.
  function listingVariantOf(item) {
    const skins = skinsOf(item.module);
    if (skins.length > 1) {
      const skin = skins.includes(state.skin) ? state.skin : skins[0];
      const skinned = item.variants.find((v) =>
        sameKey(v.category, SKIN_CATEGORY) && sameKey(v.variant, skin + '-' + state.uiMode));
      if (skinned) return skinned;
    }
    return state.uiMode === 'dark'
      ? item.variants.find((v) => sameKey(v.category, UI_MODE_CATEGORY) && sameKey(v.variant, 'dark')) || null
      : null;
  }

  function listingShotOf(item) {
    const variant = listingVariantOf(item);
    return variant ? variant.snapshotPath : item.snapshotPath;
  }

  function listingIsDark(item) {
    const variant = listingVariantOf(item);
    return !!variant && isDarkState(variant.category, variant.variant);
  }

  // Dark snapshots are often transparent with light content, so they sit on a dark tile.
  function darkTileClass(isDark) {
    return isDark ? ' is-dark' : '';
  }

  function stateGroupsOf(item) {
    const cats = {};
    item.variants.forEach((v) => {
      (cats[v.category] = cats[v.category] || []).push(v);
    });
    const groups = [{
      category: 'Base',
      items: [{ variant: 'Default', snapshotPath: item.snapshotPath, uiTreePath: item.uiTreePath || null }],
    }];
    Object.keys(cats).sort().forEach((c) => groups.push({ category: c, items: sortVariants(c, cats[c], skinsOf(item.module)) }));
    return groups;
  }

  function paletteResults() {
    const q = state.pq.trim().toLowerCase();
    const items = allItems();
    if (!q) return items.slice(0, PALETTE_LIMIT);
    return items
      .map((x) => {
        const c = x.component;
        const score = Math.max(
          fuzzyName(c.name, q),
          fuzzyName(c.functionName, q) - 5,
          contains(c.group, q) - 8,
          contains(c.packageName, q) - 14,
          contains(c.tags.join(' '), q) - 10,
          contains(x.module, q) - 6,
        );
        return { item: x, score };
      })
      .filter((x) => x.score > 0)
      .sort((a, b) => b.score - a.score)
      .slice(0, PALETTE_LIMIT)
      .map((x) => x.item);
  }

  function chipsFor(component, moduleName) {
    const out = [];
    if (moduleName) out.push({ label: moduleName, cls: 'chip--module' });
    if (component.group) out.push({ label: component.group, cls: 'chip--group' });
    const isView = component.tags.indexOf('view') > -1;
    out.push({ label: isView ? 'view' : 'composable', cls: isView ? 'chip--view' : 'chip--composable' });
    const g = (component.group || '').toLowerCase();
    component.tags
      .filter((t) => t !== 'composable' && t !== 'view' && t.toLowerCase() !== g)
      .forEach((t) => out.push({ label: t, cls: '' }));
    return out;
  }

  function chipRow(chips, limit) {
    return (limit ? chips.slice(0, limit) : chips)
      .map((c) => '<span class="chip ' + c.cls + '">' + esc(c.label) + '</span>')
      .join('');
  }

  /* ------------------------------------------------------------ ui tree */

  // uiTreePath is module-relative ("uitree/<shotId>.json"); trees sit beside images/.
  function treeUrl(moduleName, uiTreePath) {
    const base = String(uiTreePath).split(/[\\/]/).pop();
    return encodeURIComponent(moduleName) + '/uitree/' + encodeURIComponent(base);
  }

  function flattenTree(root) {
    const nodes = [];
    (function visit(node, parent, depth) {
      const index = nodes.length;
      nodes.push({ node: node, parent: parent, depth: depth });
      (node.children || []).forEach((child) => visit(child, index, depth + 1));
    })(root, -1, 0);
    return nodes;
  }

  // Fetched lazily the first time Inspect needs a state's tree, then cached per path.
  function loadTree(url) {
    let entry = treeCache.get(url);
    if (!entry) {
      entry = { status: 'loading', data: null, error: null };
      entry.promise = fetch(url)
        .then((r) => { if (!r.ok) throw new Error('HTTP ' + r.status); return r.json(); })
        .then((tree) => { entry.status = 'ok'; entry.data = { tree: tree, nodes: flattenTree(tree.root) }; })
        .catch((err) => { entry.status = 'error'; entry.error = err.message; });
      treeCache.set(url, entry);
    }
    return entry;
  }

  function currentTree() {
    const entry = inspectUrl ? treeCache.get(inspectUrl) : null;
    return entry && entry.status === 'ok' ? entry.data : null;
  }

  function elementName(node) {
    return node.composable || node.view || 'Node';
  }

  // callers sit on a component's outermost node, outermost first: the last is the component.
  function componentName(node) {
    return node.callers ? node.callers[node.callers.length - 1] : null;
  }

  function nodeLabel(node) {
    return componentName(node) || elementName(node);
  }

  // The nearest node at or above index that a component emitted (it carries callers).
  function componentNodeOf(nodes, index) {
    let i = index;
    while (i >= 0 && !nodes[i].node.callers) i = nodes[i].parent;
    return i;
  }

  // An item shows a component when its base tree's root was emitted by it (or under it).
  function showsComponent(root, component) {
    return root.composable === component || (root.callers || []).indexOf(component) > -1;
  }

  function lookupKey(component) {
    return state.route.id + '|' + component;
  }

  // Which other items show component? Base trees load lazily (shared treeCache), in
  // parallel: the open item's module first, the other modules only when it has none.
  // A miss with failed fetches is incomplete: the next request retries those trees.
  function lookupComponent(component) {
    const key = lookupKey(component);
    let entry = componentLookups.get(key);
    if (entry && !entry.incomplete) return entry;
    const id = state.route.id;
    const current = findItem(id);
    const home = current ? current.module : null;
    const candidates = allItems().filter((it) => it.uiTreePath);
    entry = { status: 'loading', matches: [], isSelf: false, failed: false, incomplete: false };
    const search = (items) => Promise.all(items.map((it) => {
      const url = treeUrl(it.module, it.uiTreePath);
      const cached = treeCache.get(url);
      if (cached && cached.status === 'error' && url !== inspectUrl) treeCache.delete(url);
      const tree = loadTree(url);
      return tree.promise.then(() => {
        if (tree.status !== 'ok') { entry.failed = true; return null; }
        return showsComponent(tree.data.tree.root, component) ? it : null;
      });
    })).then((found) => found.filter(Boolean));
    // The open item takes part only to tell "this is its entry" apart from "it has none".
    entry.promise = search(candidates.filter((it) => it.module === home))
      .then((found) => {
        entry.isSelf = found.some((it) => it.component.id === id);
        const others = found.filter((it) => it.component.id !== id);
        return others.length ? others : search(candidates.filter((it) => it.module !== home));
      })
      .then((found) => {
        entry.status = 'done';
        entry.matches = found;
        entry.incomplete = entry.failed && !found.length;
      });
    componentLookups.set(key, entry);
    return entry;
  }

  function openComponent(component) {
    const origin = state.route.id;
    const entry = lookupComponent(component);
    const settle = () => {
      if (state.route.kind !== 'detail' || state.route.id !== origin) return;
      // Navigate only if the pinned node still belongs to this component (no stale jumps).
      const data = currentTree();
      const sel = state.inspectSel;
      const stillSelected = data && sel >= 0 && sel < data.nodes.length && componentName(data.nodes[sel].node) === component;
      if (entry.matches.length === 1 && stillSelected) navTo({ kind: 'detail', id: entry.matches[0].component.id });
      else renderInspector();
    };
    if (entry.status === 'done') { settle(); return; }
    renderInspector();
    entry.promise.then(settle);
  }

  function jumpHtml(component) {
    const entry = componentLookups.get(lookupKey(component));
    const name = esc(component);
    if (entry && entry.status === 'loading') {
      return '<button type="button" class="uitree-jump is-loading" disabled>Looking up ' + name + '…</button>';
    }
    if (entry && entry.incomplete) {
      return '<button type="button" class="uitree-jump" data-jump="' + name + '" title="' +
        esc('Some showcase trees failed to load') + '">Retry: open ' + name + ' ↗</button>';
    }
    if (entry && !entry.matches.length) {
      const none = esc(entry.isSelf ? 'This is ' + component + "'s showcase entry" : 'No showcase entry for ' + component);
      return '<button type="button" class="uitree-jump" disabled title="' + none + '">' + none + '</button>';
    }
    if (entry && entry.matches.length > 1) {
      return '<div class="uitree-jump-list"><span class="label">Shown in</span>' +
        entry.matches.map((m) =>
          '<button type="button" class="uitree-jump-pick" data-pick="' + esc(m.component.id) + '">' +
          '<span class="name">' + esc(m.component.name) + '</span>' +
          (m.component.group ? '<span class="sub">' + esc(m.component.group) + '</span>' : '') +
          '</button>').join('') +
        '</div>';
    }
    return '<button type="button" class="uitree-jump" data-jump="' + name + '">Open ' + name + ' ↗</button>';
  }

  function fmt(n) {
    return String(Math.round(n * 10) / 10);
  }

  // Deepest node containing the point (dp); among equals, the later one (drawn on top).
  function nodeAt(nodes, x, y) {
    let hit = -1;
    let depth = -1;
    nodes.forEach((n, i) => {
      const b = n.node.bounds;
      if (x >= b[0] && y >= b[1] && x <= b[0] + b[2] && y <= b[1] + b[3] && n.depth >= depth) {
        hit = i;
        depth = n.depth;
      }
    });
    return hit;
  }

  // PNG px per dp. Engines may downscale (Roborazzi's resizeScale; Paparazzi's 1000 px
  // cap, which Arkive turns off), so measure it from the image rather than trusting
  // density alone.
  function pxPerDp(data) {
    const shot = $('#shot');
    const w = data.tree.size[0];
    return shot && shot.naturalWidth && w > 0 ? shot.naturalWidth / w : data.tree.density;
  }

  function hitTest(clientX, clientY) {
    const data = currentTree();
    const shot = $('#shot');
    if (!data || !shot || !shot.naturalWidth) return -1;
    const rect = shot.getBoundingClientRect();
    const toPx = shot.naturalWidth / rect.width;
    const d = pxPerDp(data);
    return nodeAt(
      data.nodes,
      (clientX - rect.left) * toPx / d,
      (clientY - rect.top) * toPx / d,
    );
  }

  function placeBox(el, data, index) {
    if (!el) return;
    if (index < 0) { el.style.display = 'none'; return; }
    const b = data.nodes[index].node.bounds;
    const d = pxPerDp(data);
    el.style.display = 'block';
    el.style.left = (b[0] * d) + 'px';
    el.style.top = (b[1] * d) + 'px';
    el.style.width = (b[2] * d) + 'px';
    el.style.height = (b[3] * d) + 'px';
  }

  function paintInspect() {
    const layer = $('#uitree-layer');
    const data = currentTree();
    if (!layer || !data) return;
    layer.style.setProperty('--inv', String(1 / state.zoom));
    placeBox($('#uitree-hover'), data, state.inspectHover);
    placeBox($('#uitree-sel'), data, state.inspectSel);
    const label = $('#uitree-label');
    const shown = state.inspectHover >= 0 ? state.inspectHover : state.inspectSel;
    if (shown < 0) { label.style.display = 'none'; return; }
    const node = data.nodes[shown].node;
    const b = node.bounds;
    const component = componentName(node);
    label.textContent = (component ? component + ' › ' : '') + elementName(node) + ' · ' +
      fmt(b[2]) + ' × ' + fmt(b[3]) + ' dp';
    label.style.display = 'block';
    const d = pxPerDp(data);
    label.style.left = (b[0] * d) + 'px';
    label.style.top = (b[1] * d) + 'px';
  }

  function textStyleHtml(ts) {
    const parts = [];
    if (ts.fontSize != null) parts.push(fmt(ts.fontSize) + 'sp');
    if (ts.fontWeight != null) parts.push('w' + ts.fontWeight);
    if (ts.lineHeight != null) parts.push('line ' + fmt(ts.lineHeight) + 'sp');
    if (ts.maxLines != null) parts.push('max ' + ts.maxLines + (ts.maxLines === 1 ? ' line' : ' lines'));
    // Only a well-formed #RRGGBBAA reaches the style attribute; anything else stays plain text.
    const swatch = /^#[0-9A-F]{8}$/i.test(ts.color || '') ? '<span class="swatch" style="background:' + ts.color + '"></span>' : '';
    return '<div class="metarow"><span class="label">Text style</span><span class="value uitree-style">' +
      (ts.color ? swatch + esc(ts.color) + ' · ' : '') +
      esc(parts.join(' · ')) +
      (ts.overflow ? ' <span class="badge-warn">⚠ overflow</span>' : '') +
      '</span></div>';
  }

  function selectedNodeHtml(data, index) {
    const path = [];
    for (let i = index; i >= 0; i = data.nodes[i].parent) path.unshift(i);
    const node = data.nodes[index].node;
    const b = node.bounds;
    const rows = [
      node.callers ? { label: 'Component', value: node.callers.join(' › '), after: jumpHtml(componentName(node)) } : null,
      {
        label: 'Element',
        value: elementName(node) + (node.id ? ' · @id/' + node.id : '') + (node.source ? ' · ' + node.source : ''),
      },
      node.view && node.composable ? { label: 'View', value: node.view } : null,
      { label: 'Bounds', value: fmt(b[0]) + ', ' + fmt(b[1]) + ' · ' + fmt(b[2]) + ' × ' + fmt(b[3]) + ' dp' },
      node.role ? { label: 'Role', value: node.role } : null,
      node.text != null ? { label: 'Text', value: node.text } : null,
      node.editableText != null ? { label: 'Editable text', value: node.editableText } : null,
      node.contentDescription ? { label: 'Content description', value: node.contentDescription } : null,
      node.testTag ? { label: 'Test tag', value: node.testTag } : null,
      node.actions ? { label: 'Actions', value: node.actions.join(', ') } : null,
      node.state ? { label: 'State', value: Object.keys(node.state).map((k) => k + ': ' + node.state[k]).join(', ') } : null,
    ].filter(Boolean);
    return '<div class="uitree-crumbs">' +
      path.map((i, n) =>
        (n ? '<span class="sep">›</span>' : '') +
        '<button type="button" class="' + (i === index ? 'is-here' : '') + '" data-uinode="' + i + '">' +
        esc(nodeLabel(data.nodes[i].node)) + '</button>').join('') +
      '</div>' +
      rows.map((r) =>
        '<div class="metarow"><span class="label">' + esc(r.label) + '</span><span class="value">' + esc(r.value) + '</span>' +
        (r.after || '') + '</div>').join('') +
      (node.textStyle ? textStyleHtml(node.textStyle) : '');
  }

  function treeListHtml(data) {
    return '<details class="uitree-list"' + (state.inspectTreeOpen ? ' open' : '') + '>' +
      '<summary>Node tree</summary>' +
      data.nodes.map((n, i) =>
        '<button type="button" class="uitree-row' + (i === state.inspectSel ? ' is-active' : '') + '" data-uinode="' + i +
        '" style="padding-left:' + (8 + n.depth * 12) + 'px">' +
        '<span class="name">' + esc(nodeLabel(n.node)) + '</span>' +
        (componentName(n.node) ? '<span class="kind">' + esc(elementName(n.node)) + '</span>' : '') +
        (n.node.text ? '<span class="sub">' + esc(n.node.text.slice(0, 40)) + '</span>' : '') +
        '</button>').join('') +
      '</details>';
  }

  function renderInspector() {
    const root = $('#inspector');
    if (!root) return;
    const entry = inspectUrl ? treeCache.get(inspectUrl) : null;
    const ok = entry && entry.status === 'ok';
    const head = '<div class="panel-title-row"><span class="panel-title">Inspector</span>' +
      (ok ? '<span class="panel-count">' + esc(plural(entry.data.nodes.length, 'node', 'nodes')) + '</span>' : '') +
      '</div>';
    if (!entry || entry.status === 'loading') {
      root.innerHTML = head + '<p class="panel-note">Loading UI tree…</p>';
      return;
    }
    if (entry.status === 'error') {
      root.innerHTML = head + '<p class="panel-note">UI tree unavailable (' + esc(entry.error) + ').</p>';
      return;
    }
    const data = entry.data;
    root.innerHTML = head +
      (state.inspectSel >= 0
        ? selectedNodeHtml(data, state.inspectSel)
        : '<p class="panel-note">Hover the snapshot to outline a node, click to pin it, <kbd>Esc</kbd> to clear.</p>') +
      treeListHtml(data);
    const details = $('.uitree-list', root);
    details.addEventListener('toggle', () => { state.inspectTreeOpen = details.open; });
    root.querySelectorAll('.uitree-row').forEach((row) => {
      row.addEventListener('mouseenter', () => { state.inspectHover = Number(row.dataset.uinode); paintInspect(); });
      row.addEventListener('mouseleave', () => { state.inspectHover = -1; paintInspect(); });
    });
  }

  function startInspect(url) {
    inspectUrl = url;
    const entry = loadTree(url);
    renderInspector();
    paintInspect();
    if (entry.status === 'loading') {
      entry.promise.then(() => {
        if (inspectUrl === url) {
          renderInspector();
          paintInspect();
        }
      });
    }
  }

  function selectAt(clientX, clientY) {
    state.inspectSel = hitTest(clientX, clientY);
    state.inspectHover = -1;
    renderInspector();
    paintInspect();
  }

  function toggleInspect() {
    if (state.route.kind !== 'detail' || state.compareCat || state.bezel) return;
    // The button only exists when the active state has a UI tree.
    if (!document.querySelector('[data-action="toggle-inspect"]')) return;
    state.inspect = !state.inspect;
    state.inspectSel = -1;
    state.inspectHover = -1;
    renderDetail();
  }

  /* ------------------------------------------------------------ routing */

  function parseHash() {
    const parts = location.hash.replace(/^#\/?/, '').split('/').map((p) => {
      try { return decodeURIComponent(p); } catch (e) { return p; }
    });
    if (parts[0] === 'component' && parts[1]) return { kind: 'detail', id: parts[1] };
    if (parts[0] === 'module' && parts[1]) {
      if (parts[2] === 'group' && parts[3]) return { kind: 'group', module: parts[1], group: parts[3] };
      return { kind: 'module', module: parts[1] };
    }
    return { kind: 'all' };
  }

  function hashFor(route) {
    if (route.kind === 'detail') return '#/component/' + encodeURIComponent(route.id);
    if (route.kind === 'module') return '#/module/' + encodeURIComponent(route.module);
    if (route.kind === 'group') {
      return '#/module/' + encodeURIComponent(route.module) + '/group/' + encodeURIComponent(route.group);
    }
    return '#/all';
  }

  function navTo(route) {
    const target = hashFor(route);
    if (location.hash === target) {
      applyRoute();
    } else {
      location.hash = target;
    }
  }

  function applyRoute() {
    const route = parseHash();
    const prev = state.route;
    if (route.kind === 'detail' && !(prev.kind === 'detail' && prev.id === route.id)) {
      const item = findItem(route.id);
      const variant = item ? listingVariantOf(item) : null;
      state.stateKey = variant ? variant.category + '|' + variant.variant : 'Base|Default';
      state.compareCat = null;
      state.zoom = 1;
      state.panX = 0;
      state.panY = 0;
      state.dims = null;
      state.fit = null;
      state.inspectSel = -1;
      state.inspectHover = -1;
    }
    state.route = route;
    state.palette = false;
    document.body.classList.remove('sidebar-open');
    renderPalette();
    render();
  }

  /* ------------------------------------------------------------ sidebar */

  function renderTree() {
    const q = state.q.trim().toLowerCase();
    const route = state.route;
    const total = allItems().length;

    const allActive = route.kind === 'all';
    let html =
      '<button type="button" class="tree-all' + (allActive ? ' is-active' : '') + '" data-nav="all">' +
      ICONS.grid +
      '<span class="label">All components</span>' +
      '<span class="count">' + total + '</span>' +
      '</button>';

    let anyMatch = false;
    DATA.modules.forEach((m) => {
      const matched = m.items.filter((it) => {
        if (!q) return true;
        const c = it.component;
        return (c.name + ' ' + c.group + ' ' + c.packageName + ' ' + c.tags.join(' '))
          .toLowerCase().indexOf(q) > -1;
      });
      if (q && matched.length === 0) return;
      anyMatch = anyMatch || matched.length > 0;

      const byGroup = {};
      matched.forEach((it) => {
        const g = groupOf(it.component);
        (byGroup[g] = byGroup[g] || []).push(it);
      });

      const modActive = route.kind === 'module' && route.module === m.name;
      html += '<div class="tree-module">' +
        '<button type="button" class="tree-module-head' + (modActive ? ' is-active' : '') + '" data-nav="module" data-module="' + esc(m.name) + '">' +
        '<span class="label">' + esc(m.name) + '</span>' +
        '<span class="count">' + esc(plural(matched.length, 'item', 'items')) + '</span>' +
        '</button>';

      Object.keys(byGroup).sort().forEach((g) => {
        const grpActive = route.kind === 'group' && route.module === m.name && route.group === g;
        html += '<div class="tree-group">' +
          '<button type="button" class="tree-group-head' + (grpActive ? ' is-active' : '') + '" data-nav="group" data-module="' + esc(m.name) + '" data-group="' + esc(g) + '">' +
          '<span class="label">' + esc(g) + '</span>' +
          '<span class="count">' + byGroup[g].length + '</span>' +
          '</button>';
        byGroup[g].forEach((it) => {
          const active = route.kind === 'detail' && route.id === it.component.id;
          html += '<button type="button" class="tree-item' + (active ? ' is-active' : '') + '" data-pick="' + esc(it.component.id) + '">' +
            '<span class="thumb"><img src="' + esc(snapUrl(m.name, it.snapshotPath)) + '" alt="" loading="lazy"></span>' +
            '<span class="label">' + esc(it.component.name) + '</span>' +
            '<span class="badge">' + (it.variants.length ? it.variants.length : '') + '</span>' +
            '</button>';
        });
        html += '</div>';
      });
      html += '</div>';
    });

    if (q && !anyMatch) {
      html += '<div class="tree-empty">No component matches “' + esc(state.q) + '”.</div>';
    }

    $('#tree').innerHTML = html;
  }

  /* ----------------------------------------------------------- overview */

  function renderOverview() {
    const route = state.route;
    const isAll = route.kind === 'all';
    const mod = isAll ? null : DATA.modules.find((m) => m.name === route.module);
    if (!isAll && !mod) {
      $('#main').innerHTML = '<div class="load-error">Module <code>' + esc(route.module) + '</code> not found.</div>';
      return;
    }

    const base = isAll ? allItems() : mod.items.map((it) => ({ ...it, module: mod.name }));
    const group = route.kind === 'group' ? route.group : null;
    const items = group ? base.filter((it) => groupOf(it.component) === group) : base;
    const variantCount = (list) => list.reduce((a, x) => a + x.variants.length, 0);

    const kind = isAll ? 'Catalogue' : (group ? 'Group' : 'Module');
    const name = isAll ? DATA.projectName : (group || mod.name);
    let meta;
    if (isAll) {
      meta = items.length + ' components across ' + DATA.modules.length + ' modules · ' +
        variantCount(items) + ' variant snapshots';
    } else if (group) {
      meta = plural(items.length, 'component', 'components') + ' in ' + mod.name + ' · ' +
        variantCount(items) + ' variant snapshots';
    } else {
      const groupCount = new Set(mod.items.map((x) => groupOf(x.component))).size;
      const vars = variantCount(mod.items);
      meta = plural(mod.items.length, 'component', 'components') + ' · ' +
        plural(groupCount, 'group', 'groups') + ' · ' +
        plural(vars, 'variant snapshot', 'variant snapshots');
    }

    const isGrid = state.view === 'grid';
    const skinNames = [...new Set(items.flatMap((it) => skinsOf(it.module)))];
    const activeSkin = state.skin || skinNames[0];
    let html =
      '<div class="overview">' +
      '<div class="ov-head">' +
      '<div class="ov-head-text">' +
      '<div class="ov-kind-row">' +
      '<span class="ov-kind">' + esc(kind) + '</span>' +
      (group
        ? '<span class="ov-in">in</span>' +
          '<button type="button" class="ov-module-link" data-nav="module" data-module="' + esc(mod.name) + '">' + esc(mod.name) + '</button>'
        : '') +
      '</div>' +
      '<h1 class="ov-title">' + esc(name) + '</h1>' +
      '<p class="ov-meta">' + esc(meta) + '</p>' +
      '</div>' +
      (skinNames.length > 1
        ? '<div class="viewtoggle">' +
          skinNames.map((skin) =>
            '<button type="button" class="' + (activeSkin === skin ? 'is-active' : '') + '" data-skin="' + esc(skin) + '">' +
            esc(skin) + '</button>').join('') +
          '</div>'
        : '') +
      (items.some(darkVariantOf)
        ? '<div class="viewtoggle">' +
          UI_MODE_ORDER.map((m) =>
            '<button type="button" class="' + (state.uiMode === m ? 'is-active' : '') + '" data-uimode="' + m + '">' +
            m.charAt(0).toUpperCase() + m.slice(1) + '</button>').join('') +
          '</div>'
        : '') +
      '<div class="viewtoggle">' +
      '<button type="button" class="' + (isGrid ? 'is-active' : '') + '" data-view="grid">' + ICONS.gridSm + 'Grid</button>' +
      '<button type="button" class="' + (isGrid ? '' : 'is-active') + '" data-view="list">' + ICONS.list + 'List</button>' +
      '</div>' +
      '</div>';

    if (isGrid) {
      html += '<div class="cards">';
      items.forEach((it) => {
        const c = it.component;
        html += '<button type="button" class="card" data-pick="' + esc(c.id) + '">' +
          '<div class="card-shot' + darkTileClass(listingIsDark(it)) + '"><img src="' + esc(snapUrl(it.module, listingShotOf(it))) + '" alt="' + esc(c.name) + '" loading="lazy"></div>' +
          '<div class="card-body">' +
          '<span class="card-name">' + esc(c.name) + '</span>' +
          '<span class="card-file">' + esc(c.fileName) + '</span>' +
          '<div class="chiprow">' + chipRow(chipsFor(c, isAll ? it.module : null), 3) + '</div>' +
          '</div>' +
          '</button>';
      });
      html += '</div>';
    } else {
      html += '<div class="rows' + (isAll ? ' is-all' : '') + '">' +
        '<div class="rows-head">' +
        '<span></span><span>Component</span>' +
        '<span class="clip">' + (isAll ? 'Module · Group' : 'Group') + '</span>' +
        '<span>Package</span><span>Tags</span><span class="right">Variants</span>' +
        '</div>';
      items.forEach((it) => {
        const c = it.component;
        const groupLabel = isAll ? it.module + ' · ' + groupOf(c) : groupOf(c);
        html += '<button type="button" class="row" data-pick="' + esc(c.id) + '">' +
          '<span class="shot' + darkTileClass(listingIsDark(it)) + '"><img src="' + esc(snapUrl(it.module, listingShotOf(it))) + '" alt="" loading="lazy"></span>' +
          '<span class="name">' + esc(c.name) + '</span>' +
          '<span class="group">' + esc(groupLabel) + '</span>' +
          '<span class="pkg">' + esc(c.packageName) + '</span>' +
          '<span class="tags">' + esc(c.tags.join(', ')) + '</span>' +
          '<span class="vars' + (it.variants.length ? '' : ' none') + '">' + (it.variants.length || '—') + '</span>' +
          '</button>';
      });
      html += '</div>';
    }

    html += '</div>';
    $('#main').innerHTML = html;
    canvasEl = null;
    stageEl = null;
    compareView = null;
  }

  /* ------------------------------------------------------------- detail */

  function flatStates(groups) {
    const flat = [];
    groups.forEach((g) => g.items.forEach((s) =>
      flat.push({ key: g.category + '|' + s.variant, category: g.category, variant: s.variant, snapshotPath: s.snapshotPath, uiTreePath: s.uiTreePath || null })));
    return flat;
  }

  function renderDetail() {
    const item = findItem(state.route.id);
    if (!item) {
      $('#main').innerHTML = '<div class="load-error">Component <code>' + esc(state.route.id) + '</code> not found.</div>';
      return;
    }
    const c = item.component;
    const groups = stateGroupsOf(item);
    const flat = flatStates(groups);
    const active = flat.find((s) => s.key === state.stateKey) || flat[0];
    const compareGroup = state.compareCat ? groups.find((g) => g.category === state.compareCat) : null;
    const hasFigma = !!(c.designNodeId && item.designFileKey);
    const figmaUrl = hasFigma
      ? 'https://www.figma.com/file/' + encodeURIComponent(item.designFileKey) + '?node-id=' + encodeURIComponent(c.designNodeId)
      : '#';
    const frameDef = FRAMES.find((f) => f.key === state.frame) || FRAMES[1];
    const shotSrc = snapUrl(item.module, active.snapshotPath);
    const shotLabel = c.name + ' · ' + active.variant;
    const hasTree = !!active.uiTreePath;
    const inspectBlocked = !!compareGroup || state.bezel;
    const inspecting = state.inspect && hasTree && !inspectBlocked;
    if (!inspecting) inspectUrl = null;
    const activeTile = darkTileClass(isDarkState(active.category, active.variant));

    let canvasInner;
    if (compareGroup) {
      // The row sits on the stage like a single shot, so zoom, pan and Fit act on all of it.
      // It stays hidden until layoutCompare has sized every image.
      canvasInner = '<div class="canvas-solo"><div class="stage" id="stage">' +
        '<div class="compare-row" id="compare-row">' +
        compareGroup.items.map((s) =>
          '<div class="compare-item">' +
          '<div class="compare-shot' + darkTileClass(isDarkState(compareGroup.category, s.variant)) + '"><img src="' + esc(snapUrl(item.module, s.snapshotPath)) + '" alt="' + esc(s.variant) + '"></div>' +
          '<div class="compare-caption"><span class="label">' + esc(s.variant) + '</span><span class="sub"></span></div>' +
          '</div>').join('') +
        '</div>' +
        '</div></div>';
    } else if (state.bezel) {
      canvasInner = '<div class="canvas-solo"><div class="stage" id="stage">' +
        '<div class="phone">' +
        '<div class="phone-screen' + activeTile + '" style="width:' + frameDef.w + 'px;height:' + frameDef.h + 'px">' +
        '<div class="phone-status"><span>9:41</span><span>▮▮▮</span></div>' +
        '<div class="phone-body"><img id="bezel-shot" src="' + esc(shotSrc) + '" alt="' + esc(shotLabel) + '"></div>' +
        '</div>' +
        '</div>' +
        '</div></div>';
    } else {
      canvasInner = '<div class="canvas-solo"><div class="stage" id="stage">' +
        '<div class="sheet' + activeTile + '"><img id="shot" src="' + esc(shotSrc) + '" alt="' + esc(shotLabel) + '">' +
        (inspecting
          ? '<div class="uitree-layer" id="uitree-layer">' +
            '<div class="uitree-box is-hover" id="uitree-hover"></div>' +
            '<div class="uitree-box is-sel" id="uitree-sel"></div>' +
            '<div class="uitree-label" id="uitree-label"></div>' +
            '</div>'
          : '') +
        '</div>' +
        '</div></div>';
    }

    const panHint = 'drag to pan · ' + MOD_KEY + ' + scroll to zoom';
    const hint = compareGroup
      ? 'compare · ' + compareGroup.category + ' · ' + panHint
      : (inspecting ? 'hover to outline · click to pin · esc clears' : panHint);

    const stateSection =
      '<div class="panel-section">' +
      '<div class="panel-title-row">' +
      '<span class="panel-title">State</span>' +
      '<span class="panel-count">' + esc(plural(flat.length, 'snapshot', 'snapshots')) + '</span>' +
      '</div>' +
      groups.map((g) => {
        const on = state.compareCat === g.category;
        return '<div class="stategroup">' +
          '<div class="stategroup-head">' +
          '<span class="stategroup-label">' + esc(g.category === 'Base' ? 'base' : g.category) + '</span>' +
          (g.items.length > 1
            ? '<button type="button" class="btn-compare' + (on ? ' is-active' : '') + '" data-compare="' + esc(g.category) + '">' + ICONS.compare + 'Compare</button>'
            : '') +
          '</div>' +
          '<div class="statechips">' +
          g.items.map((s) => {
            const key = g.category + '|' + s.variant;
            const sel = key === active.key && !state.compareCat;
            return '<button type="button" class="statechip' + (sel ? ' is-active' : '') + '" data-state="' + esc(key) + '">' + esc(s.variant) + '</button>';
          }).join('') +
          '</div>' +
          '</div>';
      }).join('') +
      (flat.length === 1
        ? '<div class="hintbox">Only the base snapshot was generated. Turn on <code>enableVariants</code> in the <code>arkive { }</code> block to add font-scale, density, layout-direction and light/dark states.</div>'
        : '') +
      '</div>';

    const canvasSection =
      '<div class="panel-section">' +
      '<div class="panel-title-row"><span class="panel-title">Canvas</span></div>' +
      '<div class="switchrow">' +
      '<span class="label">Device frame</span>' +
      '<button type="button" class="switch' + (state.bezel ? ' is-on' : '') + '" data-action="toggle-bezel"><span class="knob"></span></button>' +
      '</div>' +
      '<div class="framerow' + (state.bezel ? '' : ' is-off') + '">' +
      FRAMES.map((f) =>
        '<button type="button" class="framebtn' + (state.bezel && state.frame === f.key ? ' is-active' : '') + '" data-frame="' + esc(f.key) + '">' + esc(f.label) + '</button>').join('') +
      '</div>' +
      '<p class="panel-note">Snapshots are wrap-content crops, so the frame is only a size reference — it does not re-render the component.</p>' +
      '</div>';

    const metaRows = [
      { label: 'File', value: c.fileName },
      { label: 'Package', value: c.packageName },
      { label: 'Preview function', value: c.functionName },
      { label: 'Id', value: c.id },
      { label: 'Tags', value: c.tags.join(', ') || '—' },
      { label: 'Extra metadata', value: (c.extraMetadata || []).join(', ') || '—' },
    ];
    const sourceSection =
      '<div class="panel-section">' +
      '<div class="panel-title-row"><span class="panel-title">Source</span></div>' +
      metaRows.map((m) =>
        '<div class="metarow"><span class="label">' + esc(m.label) + '</span><span class="value">' + esc(m.value) + '</span></div>').join('') +
      '</div>';

    const designSection =
      '<div class="panel-section">' +
      '<div class="panel-title-row"><span class="panel-title">Design</span></div>' +
      (hasFigma
        ? '<div class="figma-card">' +
          '<div class="blurb">Linked to a Figma node — designers can diff the build against the source frame.</div>' +
          '<div class="node">' + esc(item.designFileKey) + ' · ' + esc(c.designNodeId) + '</div>' +
          '<a href="' + esc(figmaUrl) + '" target="_blank" rel="noopener">Open in Figma</a>' +
          '</div>'
        : '<div class="figma-none">No <code>designNodeId</code> on this component. Add one to <code>@ArkiveComposable</code> to link the Figma frame.</div>') +
      '</div>';

    const html =
      '<div class="detail">' +
      '<div class="detail-head">' +
      '<div class="crumbs">' +
      '<button type="button" data-nav="module" data-module="' + esc(item.module) + '">' + esc(item.module) + '</button>' +
      '<span>/</span>' +
      '<button type="button" data-nav="group" data-module="' + esc(item.module) + '" data-group="' + esc(groupOf(c)) + '">' + esc(groupOf(c)) + '</button>' +
      '<span>/</span><span class="here">' + esc(c.name) + '</span>' +
      '</div>' +
      '<div class="detail-head-row">' +
      '<div class="detail-head-text">' +
      '<h1 class="detail-title">' + esc(c.name) + '</h1>' +
      '<div class="detail-chips">' + chipRow(chipsFor(c, null)) +
      '<span class="detail-file">' + esc(c.fileName) + '</span>' +
      '</div>' +
      '</div>' +
      '<div class="detail-actions">' +
      '<button type="button" class="btn-copy" data-action="copy">' + ICONS.copy + 'Copy preview fn</button>' +
      (hasFigma
        ? '<a class="btn-figma" href="' + esc(figmaUrl) + '" target="_blank" rel="noopener">' + ICONS.external + 'Open in Figma</a>'
        : '') +
      '</div>' +
      '</div>' +
      '</div>' +
      '<div class="detail-body">' +
      '<div class="canvas" id="canvas">' +
      canvasInner +
      '<div class="zoombar">' +
      '<button type="button" class="icon" data-action="zoom-out">' + ICONS.minus + '</button>' +
      '<span class="pct" id="zoom-label">' + Math.round(state.zoom * 100) + '%</span>' +
      '<button type="button" class="icon" data-action="zoom-in">' + ICONS.plus + '</button>' +
      '<span class="divider"></span>' +
      '<button type="button" class="text" data-action="zoom-fit">Fit</button>' +
      '<button type="button" class="text" data-action="zoom-actual">1:1</button>' +
      (hasTree
        ? '<span class="divider"></span>' +
          '<button type="button" class="text' + (inspecting ? ' is-on' : '') + '" data-action="toggle-inspect"' +
          (inspectBlocked
            ? ' disabled title="Inspect works on the single snapshot (no compare, no device frame)"'
            : ' title="Inspect the UI tree (I)"') +
          '>Inspect</button>'
        : '') +
      '</div>' +
      '<div class="dimbadge" id="dim-label">' + (state.dims && !compareGroup ? state.dims.w + ' × ' + state.dims.h + ' px' : 'measuring…') + '</div>' +
      '<div class="canvas-hint">' + esc(hint) + '</div>' +
      '</div>' +
      '<aside class="panel" id="panel">' + (inspecting ? '<div class="panel-section" id="inspector"></div>' : '') +
      stateSection + canvasSection + sourceSection + designSection + '</aside>' +
      '</div>' +
      '</div>';

    const panelBefore = $('#panel');
    const panelScroll = panelBefore ? panelBefore.scrollTop : 0;
    $('#main').innerHTML = html;
    const panelAfter = $('#panel');
    if (panelAfter) panelAfter.scrollTop = panelScroll;

    canvasEl = $('#canvas');
    stageEl = $('#stage');
    compareView = null;
    if (compareGroup) startCompare(item, compareGroup);
    updateStage();
    bindCanvas();
    // The frame's size is fixed, so the device frame view fits right away.
    if (!compareGroup && state.bezel && stageEl) {
      setFit('bezel|' + frameDef.key, stageEl.offsetWidth, stageEl.offsetHeight);
    }
    if (inspecting) startInspect(treeUrl(item.module, active.uiTreePath));
  }

  function updateStage() {
    if (stageEl && compareView) {
      // Compare zooms by resizing the images, so captions and gaps stay readable at any zoom.
      stageEl.style.transform = 'translate(' + state.panX + 'px,' + state.panY + 'px)';
      if (compareView.ready) {
        compareView.tiles.forEach((t) => {
          if (!t.nw) return;
          t.img.style.width = (t.w * state.zoom) + 'px';
          t.img.style.height = (t.h * state.zoom) + 'px';
        });
      }
    } else if (stageEl) {
      stageEl.style.transform =
        'translate(' + state.panX + 'px,' + state.panY + 'px) scale(' + state.zoom + ')';
    }
    const label = $('#zoom-label');
    if (label) label.textContent = Math.round(state.zoom * 100) + '%';
    if (inspectUrl) paintInspect();
  }

  // The canvas content's identity and its size at zoom 1. A render that shows the same
  // content (same key) keeps zoom and pan; new content (another state, entering or
  // leaving Compare or the device frame, another frame) refits.
  function setFit(key, w, h) {
    const same = state.fit && state.fit.key === key;
    state.fit = { key: key, w: w, h: h };
    if (same) updateStage();
    else fitZoom();
  }

  // The size badge shows the active snapshot's pixels; the single shot is also the fit content.
  function measure(img) {
    if (!img || !img.isConnected || !img.naturalWidth) return;
    const w = img.naturalWidth;
    const h = img.naturalHeight;
    state.dims = { w: w, h: h };
    const dim = $('#dim-label');
    if (dim) dim.textContent = w + ' × ' + h + ' px';
    if (img.id === 'shot') setFit('shot|' + img.getAttribute('src'), w, h);
  }

  function zoomMin() {
    return compareView ? COMPARE_ZOOM_MIN : ZOOM_MIN;
  }

  function fitZoom() {
    const box = canvasEl ? canvasEl.getBoundingClientRect() : null;
    let fit = 1;
    state.panX = 0;
    state.panY = 0;
    if (box && compareView) {
      if (compareView.ready) {
        const availW = box.width - FIT_MARGIN;
        fit = compareFit(compareView, availW, box.height - FIT_MARGIN);
        // A row too wide to fit at any zoom starts at its first tile, to be panned from there.
        const rowW = compareSize(compareView, fit).w;
        if (rowW > availW) state.panX = (rowW - availW) / 2;
      }
    } else if (box && state.fit) {
      fit = Math.min(1, (box.width - FIT_MARGIN) / state.fit.w, (box.height - FIT_MARGIN) / state.fit.h);
    }
    state.zoom = Math.max(zoomMin(), fit);
    updateStage();
  }

  /* ------------------------------------------------------------ compare */

  // Compare waits for every image and UI tree of the category, then sizes the row.
  function startCompare(item, group) {
    const row = $('#compare-row');
    if (!row) return;
    const view = { category: group.category, row: row, ready: false, tiles: [] };
    compareView = view;
    const waits = [];
    row.querySelectorAll('.compare-item').forEach((el, i) => {
      const s = group.items[i];
      const tree = s.uiTreePath ? loadTree(treeUrl(item.module, s.uiTreePath)) : null;
      const img = $('img', el);
      view.tiles.push({ variant: s.variant, img: img, caption: $('.compare-caption', el), tree: tree });
      waits.push(imageSettled(img));
      if (tree) waits.push(tree.promise);
    });
    Promise.all(waits).then(() => {
      if (compareView === view) layoutCompare(view);
    });
  }

  function imageSettled(img) {
    if (img.complete) return Promise.resolve();
    return new Promise((resolve) => {
      img.addEventListener('load', resolve, { once: true });
      img.addEventListener('error', resolve, { once: true });
    });
  }

  // Each tile's PNG pixels per dp, all from one source: the UI trees (exact, and they also
  // catch an engine's downscaling), else the density bucket names, else unknown (null).
  function tileDensities(view) {
    const tiles = view.tiles;
    const fromTree = (t) => {
      const ok = t.nw && t.tree && t.tree.status === 'ok' && t.tree.data.tree.size[0] > 0;
      return ok ? t.nw / t.tree.data.tree.size[0] : 0;
    };
    const trees = tiles.map(fromTree);
    if (trees.every((d) => d > 0)) return trees;
    if (view.category.toLowerCase() === 'density') {
      const named = tiles.map((t) => DENSITY_SCALE[t.variant.toLowerCase()] || parseFloat(t.variant));
      if (named.every((d) => d > 0)) return named;
    }
    return null;
  }

  // Sizes every image on one scale. When the densities differ (the density category), the
  // badge toggles between dp (every image at its dp size, so layouts line up; 100% = 1 dp
  // per CSS pixel) and px (true pixels, to compare resolution; 100% = 1 image pixel per CSS
  // pixel). Otherwise the two only differ by one factor, and the row shows true pixels.
  function layoutCompare(view) {
    view.tiles.forEach((t) => {
      t.nw = t.img.naturalWidth;
      t.nh = t.img.naturalHeight;
    });
    const densities = tileDensities(view);
    view.mixed = !!densities && Math.max(...densities) / Math.min(...densities) > DENSITY_TOLERANCE;
    view.mode = view.mixed ? state.compareScale : 'px';
    view.tiles.forEach((t, i) => {
      const f = view.mode === 'dp' ? 1 / densities[i] : 1;
      t.w = t.nw * f;
      t.h = t.nh * f;
      $('.sub', t.caption).textContent = t.nw ? t.nw + ' × ' + t.nh + ' px' : 'not loaded';
    });
    // Captions and gaps keep their CSS size at every zoom; measure them once.
    view.gap = parseFloat(getComputedStyle(view.row).columnGap) || 0;
    const captionGap = parseFloat(getComputedStyle(view.tiles[0].caption.parentNode).rowGap) || 0;
    const captions = view.tiles.map((t) => t.caption.getBoundingClientRect());
    view.tiles.forEach((t, i) => { t.capW = captions[i].width; });
    view.capH = Math.max(...captions.map((r) => r.height)) + captionGap;
    view.ready = true;
    view.row.classList.add('is-ready');
    renderCompareBadge(view);
    setFit('compare|' + view.category + '|' + view.mode);
  }

  // Row size at zoom z: the images scale, captions and gaps don't.
  function compareSize(view, z) {
    let w = view.gap * (view.tiles.length - 1);
    let h = 0;
    view.tiles.forEach((t) => {
      w += Math.max(t.w * z, t.capW);
      h = Math.max(h, t.h * z);
    });
    return { w: w, h: h + view.capH };
  }

  // The largest zoom up to 1 at which the whole row fits (bisected: captions don't scale).
  // When the captions alone are too wide for the canvas (narrow screens), no zoom fits; the
  // row then fits its height only, so the images stay legible and the row pans sideways.
  function compareFit(view, availW, availH) {
    const fitsHeight = (z) => compareSize(view, z).h <= availH;
    const fits = (z) => fitsHeight(z) && compareSize(view, z).w <= availW;
    const test = fits(COMPARE_ZOOM_MIN) ? fits : fitsHeight;
    if (test(1)) return 1;
    let lo = COMPARE_ZOOM_MIN;
    let hi = 1;
    for (let i = 0; i < 20; i++) {
      const mid = (lo + hi) / 2;
      if (test(mid)) lo = mid;
      else hi = mid;
    }
    return lo;
  }

  // In Compare the size badge names the scale (each caption carries its image's pixels).
  function renderCompareBadge(view) {
    const dim = $('#dim-label');
    if (!dim) return;
    if (!view.mixed) {
      dim.classList.remove('is-toggle');
      dim.textContent = plural(view.tiles.length, 'snapshot', 'snapshots') + ' · true pixels';
      return;
    }
    const option = (scale, label, title) =>
      '<button type="button" class="' + (view.mode === scale ? 'is-active' : '') + '" data-action="compare-scale" data-scale="' +
      scale + '" title="' + esc(title) + '">' + label + '</button>';
    dim.classList.add('is-toggle');
    dim.innerHTML = '<span>Size by</span>' +
      option('dp', 'dp', 'Every snapshot at its size in dp, so layouts line up (100% = 1 dp per pixel)') +
      option('px', 'px', 'Every snapshot at its true pixel size, to compare resolution (100% = 1 image pixel per pixel)');
  }

  function bindCanvas() {
    if (!canvasEl) return;

    const shot = $('#shot') || $('#bezel-shot');
    if (shot) {
      if (shot.complete && shot.naturalWidth) {
        requestAnimationFrame(() => measure(shot));
      } else {
        shot.addEventListener('load', () => measure(shot));
      }
    }

    let lastPressPanned = false;
    // Pointer events, so a finger pans too (the canvas sets touch-action: none).
    canvasEl.addEventListener('pointerdown', (e) => {
      if (!e.isPrimary || e.target.closest('button')) return;
      const id = e.pointerId;
      const sx = e.clientX;
      const sy = e.clientY;
      const ox = state.panX;
      const oy = state.panY;
      let panning = false;
      const move = (ev) => {
        if (ev.pointerId !== id) return;
        // A press that moves less than CLICK_SLOP stays a click (inspect selection).
        if (!panning && Math.hypot(ev.clientX - sx, ev.clientY - sy) < CLICK_SLOP) return;
        panning = true;
        state.panX = ox + (ev.clientX - sx);
        state.panY = oy + (ev.clientY - sy);
        updateStage();
      };
      const up = (ev) => {
        if (ev.pointerId !== id) return;
        window.removeEventListener('pointermove', move);
        window.removeEventListener('pointerup', up);
        window.removeEventListener('pointercancel', up);
        lastPressPanned = panning;
        if (!panning && inspectUrl && ev.type === 'pointerup') selectAt(ev.clientX, ev.clientY);
      };
      window.addEventListener('pointermove', move);
      window.addEventListener('pointerup', up);
      window.addEventListener('pointercancel', up);
    });

    // Keeps a mouse press from dragging the image or selecting text.
    canvasEl.addEventListener('mousedown', (e) => {
      if (!e.target.closest('button')) e.preventDefault();
    });

    // Double-click: pin the component the node under the cursor belongs to and open its entry.
    canvasEl.addEventListener('dblclick', (e) => {
      const data = currentTree();
      if (!inspectUrl || !data || lastPressPanned || e.target.closest('button')) return;
      const index = componentNodeOf(data.nodes, hitTest(e.clientX, e.clientY));
      if (index < 0) return;
      state.inspectSel = index;
      state.inspectHover = -1;
      paintInspect();
      openComponent(componentName(data.nodes[index].node));
    });

    canvasEl.addEventListener('mousemove', (e) => {
      if (!inspectUrl || e.buttons) return;
      const index = hitTest(e.clientX, e.clientY);
      if (index !== state.inspectHover) {
        state.inspectHover = index;
        paintInspect();
      }
    });

    canvasEl.addEventListener('mouseleave', () => {
      if (inspectUrl && state.inspectHover >= 0) {
        state.inspectHover = -1;
        paintInspect();
      }
    });

    // ctrlKey also covers trackpad pinches, which would otherwise zoom the whole page.
    canvasEl.addEventListener('wheel', (e) => {
      e.preventDefault();
      if (e.ctrlKey || e.metaKey) {
        state.zoom = Math.min(ZOOM_MAX, Math.max(zoomMin(), state.zoom * (e.deltaY > 0 ? 0.92 : 1.08)));
      } else {
        state.panX -= e.deltaX;
        state.panY -= e.deltaY;
      }
      updateStage();
    }, { passive: false });
  }

  /* ------------------------------------------------------------ palette */

  function renderPalette() {
    const root = $('#palette-root');
    if (!state.palette) {
      root.innerHTML = '';
      return;
    }
    root.innerHTML =
      '<div class="palette-overlay" data-action="close-palette">' +
      '<div class="palette">' +
      '<div class="palette-head">' +
      ICONS.search +
      '<input type="text" id="palette-input" placeholder="Search components, groups, packages, tags…" autocomplete="off">' +
      '<kbd>esc</kbd>' +
      '</div>' +
      '<div class="palette-list" id="palette-list"></div>' +
      '<div class="palette-foot"><span>↑↓ navigate</span><span>↵ open</span><span>esc close</span></div>' +
      '</div>' +
      '</div>';

    // Clicks inside the palette must not bubble to the overlay's close action, but
    // stopping propagation also hides them from the delegated document handler — so
    // result picks are resolved here, before the click dies.
    $('.palette', root).addEventListener('click', (e) => {
      const pick = e.target.closest('[data-pick]');
      if (pick) navTo({ kind: 'detail', id: pick.dataset.pick });
      e.stopPropagation();
    });
    const input = $('#palette-input');
    input.value = state.pq;
    input.addEventListener('input', () => {
      state.pq = input.value;
      state.pi = 0;
      renderPaletteList();
    });
    input.focus();
    renderPaletteList();
  }

  function renderPaletteList() {
    const list = $('#palette-list');
    if (!list) return;
    const results = paletteResults();
    if (results.length === 0) {
      list.innerHTML = '<div class="palette-empty">Nothing matches “' + esc(state.pq) + '”</div>';
      return;
    }
    list.innerHTML = results.map((r, i) =>
      '<button type="button" class="pal-item' + (i === state.pi ? ' is-active' : '') + '" data-pick="' + esc(r.component.id) + '" data-pi="' + i + '">' +
      '<span class="thumb"><img src="' + esc(snapUrl(r.module, r.snapshotPath)) + '" alt="" loading="lazy"></span>' +
      '<span class="text">' +
      '<span class="name">' + esc(r.component.name) + '</span>' +
      '<span class="sub">' + esc(r.component.packageName + '.' + r.component.functionName) + '</span>' +
      '</span>' +
      '<span class="module">' + esc(r.module) + '</span>' +
      '</button>').join('');

    list.querySelectorAll('.pal-item').forEach((el) => {
      el.addEventListener('mouseenter', () => {
        const i = Number(el.dataset.pi);
        if (i !== state.pi) {
          state.pi = i;
          list.querySelectorAll('.pal-item').forEach((n) =>
            n.classList.toggle('is-active', Number(n.dataset.pi) === i));
        }
      });
    });
  }

  function openPalette() {
    state.palette = true;
    state.pq = '';
    state.pi = 0;
    renderPalette();
  }

  function closePalette() {
    state.palette = false;
    renderPalette();
  }

  /* -------------------------------------------------------------- toast */

  function showToast(text) {
    const root = $('#toast-root');
    root.innerHTML = '<div class="toast">' + ICONS.check + '<span>' + esc(text) + '</span></div>';
    clearTimeout(toastTimer);
    toastTimer = setTimeout(() => { root.innerHTML = ''; }, TOAST_MS);
  }

  function copyPreviewFn() {
    const item = findItem(state.route.id);
    if (!item) return;
    const c = item.component;
    const text = c.packageName + '.' + c.functionName;
    if (navigator.clipboard && navigator.clipboard.writeText) {
      navigator.clipboard.writeText(text).catch(() => {});
    } else {
      const ta = document.createElement('textarea');
      ta.value = text;
      document.body.appendChild(ta);
      ta.select();
      try { document.execCommand('copy'); } catch (e) { /* best effort */ }
      ta.remove();
    }
    showToast('Copied ' + c.functionName);
  }

  /* ------------------------------------------------------------- render */

  function render() {
    if (!DATA) return;
    renderTree();
    if (state.route.kind === 'detail') {
      renderDetail();
    } else {
      renderOverview();
    }
  }

  /* -------------------------------------------------------------- wiring */

  document.addEventListener('click', (e) => {
    const target = e.target.closest('[data-action], [data-nav], [data-pick], [data-view], [data-uimode], [data-skin], [data-state], [data-compare], [data-frame], [data-uinode], [data-jump]');
    if (!target) return;

    if (target.dataset.jump) {
      openComponent(target.dataset.jump);
      return;
    }

    if (target.dataset.uinode) {
      state.inspectSel = Number(target.dataset.uinode);
      renderInspector();
      paintInspect();
      return;
    }

    if (target.dataset.pick) {
      navTo({ kind: 'detail', id: target.dataset.pick });
      return;
    }
    if (target.dataset.nav === 'all') { navTo({ kind: 'all' }); return; }
    if (target.dataset.nav === 'module') { navTo({ kind: 'module', module: target.dataset.module }); return; }
    if (target.dataset.nav === 'group') {
      navTo({ kind: 'group', module: target.dataset.module, group: target.dataset.group });
      return;
    }
    if (target.dataset.view) {
      state.view = target.dataset.view;
      renderOverview();
      return;
    }
    if (target.dataset.uimode || target.dataset.skin) {
      if (target.dataset.uimode) state.uiMode = target.dataset.uimode;
      if (target.dataset.skin) state.skin = target.dataset.skin;
      renderOverview();
      return;
    }
    if (target.dataset.state) {
      state.stateKey = target.dataset.state;
      state.compareCat = null;
      state.dims = null;
      state.fit = null;
      state.inspectSel = -1;
      state.inspectHover = -1;
      renderDetail();
      return;
    }
    if (target.dataset.compare) {
      // Entering, switching or leaving Compare always refits what is shown next.
      state.compareCat = state.compareCat === target.dataset.compare ? null : target.dataset.compare;
      state.fit = null;
      renderDetail();
      return;
    }
    if (target.dataset.frame) {
      if (!state.bezel) return;
      state.frame = target.dataset.frame;
      renderDetail();
      return;
    }

    switch (target.dataset.action) {
      case 'open-palette': openPalette(); break;
      case 'close-palette': closePalette(); break;
      case 'toggle-sidebar': document.body.classList.toggle('sidebar-open'); break;
      case 'close-sidebar': document.body.classList.remove('sidebar-open'); break;
      case 'copy': copyPreviewFn(); break;
      case 'toggle-inspect': toggleInspect(); break;
      case 'toggle-bezel':
        state.bezel = !state.bezel;
        renderDetail();
        break;
      case 'compare-scale':
        state.compareScale = target.dataset.scale;
        if (compareView && compareView.ready) layoutCompare(compareView);
        break;
      case 'zoom-in':
        state.zoom = Math.min(ZOOM_MAX, state.zoom * 1.25);
        updateStage();
        break;
      case 'zoom-out':
        state.zoom = Math.max(zoomMin(), state.zoom / 1.25);
        updateStage();
        break;
      case 'zoom-fit': fitZoom(); break;
      case 'zoom-actual':
        state.zoom = 1;
        state.panX = 0;
        state.panY = 0;
        updateStage();
        break;
      default: break;
    }
  });

  document.addEventListener('keydown', (e) => {
    if ((e.metaKey || e.ctrlKey) && e.key.toLowerCase() === 'k') {
      e.preventDefault();
      openPalette();
      return;
    }
    const typing = e.target.closest && e.target.closest('input, textarea');
    if (!state.palette && !typing && state.route.kind === 'detail' && !e.metaKey && !e.ctrlKey && !e.altKey) {
      if (e.key === 'i' || e.key === 'I') {
        e.preventDefault();
        toggleInspect();
        return;
      }
      if (e.key === 'Escape' && inspectUrl && (state.inspectSel >= 0 || state.inspectHover >= 0)) {
        state.inspectSel = -1;
        state.inspectHover = -1;
        renderInspector();
        paintInspect();
        return;
      }
    }
    if (!state.palette) return;
    if (e.key === 'Escape') {
      e.preventDefault();
      closePalette();
      return;
    }
    const results = paletteResults();
    if (e.key === 'ArrowDown') {
      e.preventDefault();
      state.pi = Math.min(state.pi + 1, results.length - 1);
      renderPaletteList();
    }
    if (e.key === 'ArrowUp') {
      e.preventDefault();
      state.pi = Math.max(state.pi - 1, 0);
      renderPaletteList();
    }
    if (e.key === 'Enter' && results[state.pi]) {
      e.preventDefault();
      navTo({ kind: 'detail', id: results[state.pi].component.id });
    }
  });

  $('#tree-filter').addEventListener('input', (e) => {
    state.q = e.target.value;
    renderTree();
  });

  window.addEventListener('hashchange', applyRoute);

  /* --------------------------------------------------------------- boot */

  async function boot() {
    $('#search-kbd').textContent = MOD_KEY + 'K';
    try {
      const response = await fetch('arkive-showcase.json');
      if (!response.ok) throw new Error('HTTP ' + response.status);
      DATA = await response.json();
    } catch (error) {
      $('#main').innerHTML =
        '<div class="load-error">Could not load <code>arkive-showcase.json</code> (' + esc(error.message) + ').<br><br>' +
        'If you opened this file directly, serve the showcase directory instead, e.g. ' +
        '<code>python3 -m http.server</code> — or publish it to GitHub Pages.</div>';
      return;
    }

    const total = allItems().length;
    $('#brand-project').textContent = DATA.projectName || '';
    $('#search-label').textContent = 'Search ' + total + ' components…';
    $('#module-count').textContent = plural(DATA.modules.length, 'module', 'modules');
    document.title = 'Arkive Showcase — ' + (DATA.projectName || '');

    state.route = parseHash();
    render();
  }

  boot();
})();
