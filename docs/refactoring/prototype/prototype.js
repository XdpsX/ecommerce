/* Presentation-only prototype. No requests, credentials processing or mutations. */
const icons = {
  home: '<path d="m3 10 9-7 9 7v10a1 1 0 0 1-1 1h-5v-7H9v7H4a1 1 0 0 1-1-1Z"/>',
  grid: '<rect x="3" y="3" width="7" height="7" rx="1"/><rect x="14" y="3" width="7" height="7" rx="1"/><rect x="3" y="14" width="7" height="7" rx="1"/><rect x="14" y="14" width="7" height="7" rx="1"/>',
  tag: '<path d="m3 3 8 .1 10 10-8 8L3 11Z"/><circle cx="7.5" cy="7.5" r="1"/>',
  sliders:
    '<path d="M4 7h16M4 17h16"/><circle cx="9" cy="7" r="2"/><circle cx="15" cy="17" r="2"/>',
  store:
    '<path d="m3 9 2-6h14l2 6M4 13v8h16v-8M9 21v-7h6v7M3 9a3 3 0 0 0 6 0 3 3 0 0 0 6 0 3 3 0 0 0 6 0Z"/>',
  search: '<circle cx="10.5" cy="10.5" r="6.5"/><path d="m16 16 5 5"/>',
  plus: '<path d="M12 5v14M5 12h14"/>',
  chevron: '<path d="m9 5 7 7-7 7"/>',
  left: '<path d="m15 5-7 7 7 7"/>',
  sort: '<path d="M8 4v16m-4-4 4 4 4-4M16 20V4m-4 4 4-4 4 4"/>',
  arrow: '<path d="M12 4v16m-5-5 5 5 5-5"/>',
  trash: '<path d="M3 6h18M9 6V3h6v3M5 6l1 15h12l1-15M10 10v7M14 10v7"/>',
  pencil: '<path d="m16 3 5 5-12 12-6 1 1-6Z M13 6l5 5"/>',
  down: '<path d="m6 9 6 6 6-6"/>',
  help: '<circle cx="12" cy="12" r="9"/><path d="M9.5 9a2.5 2.5 0 1 1 4 2c-1 .5-1.5 1-1.5 2M12 17h.01"/>',
  sun: '<circle cx="12" cy="12" r="4"/><path d="M12 2v2M12 20v2M2 12h2M20 12h2m-15-7 1.5 1.5M17.5 17.5 19 19M5 19l1.5-1.5M17.5 6.5 19 5"/>',
  moon: '<path d="M20.5 13A8.5 8.5 0 0 1 11 3.5 8.5 8.5 0 1 0 20.5 13Z"/>',
  more: '<circle cx="5" cy="12" r="1"/><circle cx="12" cy="12" r="1"/><circle cx="19" cy="12" r="1"/>',
  globe:
    '<circle cx="12" cy="12" r="9"/><path d="M3 12h18M12 3a18 18 0 0 0 0 18 18 18 0 0 0 0-18Z"/>',
  lock: '<rect x="5" y="10" width="14" height="11" rx="2"/><path d="M8 10V7a4 4 0 0 1 8 0v3"/>',
  close: '<path d="m6 6 12 12M6 18 18 6"/>',
  info: '<circle cx="12" cy="12" r="9"/><path d="M12 11v6M12 7h.01"/>',
  menu: '<path d="M4 6h16M4 12h16M4 18h16"/>',
  image:
    '<rect x="3" y="3" width="18" height="18" rx="2"/><circle cx="8" cy="8" r="1"/><path d="m3 17 6-6 5 5 3-3 4 4"/>',
};
const icon = (name) =>
  `<svg viewBox="0 0 24 24" aria-hidden="true">${icons[name] || icons.info}</svg>`;
const copy = {
  skip: ["Skip to content", "Đến nội dung chính"],
  prototype: ["Design preview · sample data", "Bản thiết kế · dữ liệu mẫu"],
  scene: ["Preview state", "Trạng thái xem thử"],
  identity: ["Identity login", "Trang đăng nhập Identity"],
  backoffice: ["Backoffice preview", "Xem Backoffice"],
  catalog: ["Catalog", "Danh mục"],
  platform: ["Platform", "Nền tảng"],
  home: ["Home", "Trang chủ"],
  categories: ["Categories", "Danh mục"],
  categoryList: ["List", "Danh sách"],
  categoryStructure: ["Structure", "Cấu trúc"],
  brands: ["Brands", "Thương hiệu"],
  options: ["Variant options", "Tùy chọn biến thể"],
  shops: ["Shops", "Cửa hàng"],
  administrator: ["Platform administrator", "Quản trị viên nền tảng"],
  demoName: ["Demo administrator", "Quản trị viên mẫu"],
  language: ["Language", "Ngôn ngữ"],
  toLight: ["Switch to light mode", "Chuyển sang giao diện sáng"],
  toDark: ["Switch to dark mode", "Chuyển sang giao diện tối"],
  description: [
    "Manage brand details, availability and logos.",
    "Quản lý thông tin, trạng thái hiển thị và logo thương hiệu.",
  ],
  newBrand: ["New brand", "Thêm thương hiệu"],
  search: ["Search", "Tìm kiếm"],
  searchFunctions: ["Search functions…", "Tìm chức năng…"],
  backofficeFunctions: [
    "Search Backoffice functions",
    "Tìm chức năng Backoffice",
  ],
  searchPlaceholder: ["Search by name or slug…", "Tìm theo tên hoặc slug…"],
  anyStatus: ["Any status", "Mọi trạng thái"],
  anyVisibility: ["Any visibility", "Mọi chế độ hiển thị"],
  active: ["Active", "Hoạt động"],
  inactive: ["Inactive", "Không hoạt động"],
  public: ["Public", "Công khai"],
  private: ["Private", "Riêng tư"],
  clear: ["Clear", "Xóa bộ lọc"],
  name: ["Name", "Tên"],
  slug: ["Slug", "Slug"],
  status: ["Status", "Trạng thái"],
  visibility: ["Visibility", "Hiển thị"],
  updated: ["Updated", "Cập nhật"],
  updatedBy: ["Updated by", "Người cập nhật"],
  actions: ["Actions", "Thao tác"],
  edit: ["Edit", "Chỉnh sửa"],
  delete: ["Delete", "Xóa"],
  previous: ["Previous page", "Trang trước"],
  next: ["Next page", "Trang sau"],
  rows: ["Rows per page", "Số dòng mỗi trang"],
  createTitle: ["Create brand", "Thêm thương hiệu"],
  editTitle: ["Edit brand", "Chỉnh sửa thương hiệu"],
  editorSubtitle: [
    "Brand details and independent logo reference.",
    "Thông tin thương hiệu và tham chiếu logo độc lập.",
  ],
  close: ["Close editor", "Đóng trình chỉnh sửa"],
  details: ["Brand details", "Thông tin thương hiệu"],
  nameHelp: [
    "1–100 Unicode characters after trimming and normalization.",
    "1–100 ký tự Unicode sau khi bỏ khoảng trắng và chuẩn hóa.",
  ],
  slugCreate: [
    "Leave blank to generate on create. Suggestions are not reserved.",
    "Để trống để tạo slug khi lưu mới. Gợi ý không được giữ chỗ.",
  ],
  slugEdit: [
    "Lowercase letters, numbers and single hyphens. Maximum 100 characters.",
    "Chữ thường, số và dấu gạch nối đơn. Tối đa 100 ký tự.",
  ],
  regenerate: ["Regenerate slug", "Tạo lại slug"],
  descriptionField: ["Description", "Mô tả"],
  chars: ["chars", "ký tự"],
  statusHelpLabel: ["About brand status", "Về trạng thái thương hiệu"],
  visibilityHelpLabel: ["About brand visibility", "Về chế độ hiển thị"],
  statusHelp: [
    "Status and visibility are independent. A brand is eligible for storefront display only when Active and Public.",
    "Trạng thái và chế độ hiển thị độc lập. Thương hiệu chỉ đủ điều kiện hiển thị ngoài storefront khi Hoạt động và Công khai.",
  ],
  availability: ["Availability", "Trạng thái hiển thị"],
  visibilityHelp: [
    "Status and visibility are independent. A brand is eligible for storefront display only when Active and Public.",
    "Trạng thái và chế độ hiển thị độc lập. Thương hiệu chỉ đủ điều kiện hiển thị ngoài storefront khi Hoạt động và Công khai.",
  ],
  logo: ["Brand logo", "Logo thương hiệu"],
  logoHelp: ["JPEG or PNG · up to 5 MiB", "JPEG hoặc PNG · tối đa 5 MiB"],
  choose: ["Choose logo", "Chọn logo"],
  remove: ["Remove logo", "Gỡ logo"],
  keep: ["Keep current logo", "Giữ logo hiện tại"],
  logoEmpty: ["No logo", "Chưa có logo"],
  mediaUnavailable: [
    "Media is unavailable. You can still save details without changing the logo.",
    "Media đang không khả dụng. Bạn vẫn có thể lưu thông tin mà không đổi logo.",
  ],
  removal: [
    "The logo reference will be removed on save. Media bytes are retained.",
    "Tham chiếu logo sẽ được gỡ khi lưu. Dữ liệu ảnh vẫn được giữ lại.",
  ],
  selectedFile: [
    "File selected for preview only. Nothing was uploaded or verified.",
    "Đã chọn tệp để xem thử. Chưa tải lên hoặc xác minh dữ liệu.",
  ],
  nameInvalid: [
    "Enter a name with 1–100 Unicode characters.",
    "Nhập tên chứa 1–100 ký tự Unicode.",
  ],
  slugInvalid: [
    "Enter a lowercase slug of up to 100 characters, using single hyphens.",
    "Nhập slug chữ thường tối đa 100 ký tự, dùng gạch nối đơn.",
  ],
  descriptionInvalid: [
    "Use 4,000 characters or fewer.",
    "Nhập tối đa 4.000 ký tự.",
  ],
  save: ["Save brand", "Lưu thương hiệu"],
  cancel: ["Cancel", "Hủy"],
  unsaved: ["Unsaved changes", "Thay đổi chưa lưu"],
  noChanges: ["No changes yet", "Chưa có thay đổi"],
  previewOnly: [
    "Preview only — no changes were saved.",
    "Chỉ xem thử — chưa lưu thay đổi nào.",
  ],
  demoForm: [
    "Use sample values only. This prototype sends no data.",
    "Chỉ dùng dữ liệu mẫu. Prototype không gửi dữ liệu.",
  ],
  history: ["Record history", "Lịch sử bản ghi"],
  conflictTitle: [
    "This brand changed while you were editing.",
    "Thương hiệu đã thay đổi trong lúc bạn chỉnh sửa.",
  ],
  conflictBody: [
    "Review the latest values before another save. Your draft is preserved.",
    "Xem lại giá trị mới nhất trước khi lưu tiếp. Bản nháp vẫn được giữ.",
  ],
  latest: ["Latest saved name · version 4", "Tên mới nhất · phiên bản 4"],
  draft: ["Your draft", "Bản nháp của bạn"],
  reviewLatest: ["Review latest values", "Xem giá trị mới nhất"],
  uncertainTitle: [
    "The save result is uncertain.",
    "Chưa xác định được kết quả lưu.",
  ],
  uncertainBody: [
    "A current record cannot prove whether your request saved. Keep this draft and check the current state before another attempt.",
    "Bản ghi hiện tại không chứng minh yêu cầu đã lưu hay chưa. Giữ bản nháp và kiểm tra trạng thái trước khi thử lại.",
  ],
  uncertainCreate: [
    "A matching brand is not proof that this create succeeded. Retrying may create a duplicate.",
    "Thương hiệu trùng khớp không chứng minh yêu cầu tạo đã thành công. Thử lại có thể tạo bản ghi trùng.",
  ],
  check: ["Check current state", "Kiểm tra trạng thái hiện tại"],
  stillUncertain: [
    "Review only — result remains uncertain. No request was sent.",
    "Chỉ xem thử — kết quả vẫn chưa xác định. Không có yêu cầu được gửi.",
  ],
  discardTitle: ["Discard unsaved changes?", "Bỏ thay đổi chưa lưu?"],
  discardBody: [
    "Your draft will be lost. Nothing has been saved in this preview.",
    "Bản nháp sẽ bị bỏ. Chưa có dữ liệu nào được lưu trong bản xem thử.",
  ],
  continue: ["Continue editing", "Tiếp tục chỉnh sửa"],
  discard: ["Discard changes", "Bỏ thay đổi"],
  deleteTitle: ["Delete brand?", "Xóa thương hiệu?"],
  deleteBody: [
    "This action cannot be undone. This is a confirmation preview only; no record will be deleted.",
    "Thao tác này không thể hoàn tác. Đây chỉ là bản xem thử xác nhận; không có bản ghi nào bị xóa.",
  ],
  emptyTitle: ["No matching brands", "Không có thương hiệu phù hợp"],
  emptyBody: [
    "Try a different name or clear your filters.",
    "Thử tên khác hoặc xóa bộ lọc.",
  ],
  errorTitle: ["Brands could not be loaded", "Không thể tải thương hiệu"],
  errorBody: [
    "Try again. Your filters will stay in place.",
    "Thử lại. Bộ lọc của bạn vẫn được giữ.",
  ],
  retry: ["Try again", "Thử lại"],
  readOnly: [
    "Read-only preview. Brand write and delete actions are unavailable.",
    "Bản xem chỉ đọc. Không thể chỉnh sửa hoặc xóa thương hiệu.",
  ],
  deniedTitle: ["You cannot view brands", "Bạn không thể xem thương hiệu"],
  deniedBody: [
    "Brand read permission is required. This does not sign you out.",
    "Cần quyền đọc thương hiệu. Bạn vẫn đang đăng nhập.",
  ],
  signIn: ["Sign in to Commerce", "Đăng nhập Commerce"],
  signInDescription: [
    "Use your administrator account to continue to the Backoffice.",
    "Dùng tài khoản quản trị để tiếp tục đến Backoffice.",
  ],
  username: ["Username", "Tên đăng nhập"],
  password: ["Password", "Mật khẩu"],
  submit: ["Sign in", "Đăng nhập"],
  loginError: [
    "We could not sign you in. Check your details and try again.",
    "Không thể đăng nhập. Vui lòng kiểm tra thông tin và thử lại.",
  ],
  loginNote: [
    "Design preview only. Do not enter real credentials. Sign in shows the error presentation; it does not authenticate.",
    "Chỉ xem thử thiết kế. Không nhập thông tin đăng nhập thật. Nút Đăng nhập chỉ hiển thị lỗi, không xác thực.",
  ],
  return: ["Back to Backoffice", "Quay về Backoffice"],
  menu: ["Open navigation", "Mở điều hướng"],
  closeMenu: ["Close navigation", "Đóng điều hướng"],
  applied: ["Filters applied", "Đã áp dụng bộ lọc"],
  normal: ["Default", "Mặc định"],
  loading: ["Loading", "Đang tải"],
  empty: ["Empty results", "Không có kết quả"],
  error: ["Load error", "Lỗi tải dữ liệu"],
  readonly: ["Read-only", "Chỉ đọc"],
  denied: ["Read denied", "Không có quyền đọc"],
  validation: ["Editor · validation", "Trình sửa · lỗi nhập liệu"],
  conflict: ["Editor · conflict", "Trình sửa · xung đột"],
  uncertain: ["Editor · uncertain save", "Trình sửa · kết quả chưa rõ"],
  media: ["Editor · media unavailable", "Trình sửa · Media không khả dụng"],
  authError: ["Authentication error", "Lỗi xác thực"],
  noAuthError: ["Credential entry", "Nhập thông tin đăng nhập"],
};
const esc = (value) =>
  String(value).replace(
    /[&<>"']/g,
    (c) =>
      ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" })[
        c
      ],
  );
const params = new URLSearchParams(location.search);
let language =
  params.get("lang") === "vi"
    ? "vi"
    : params.get("lang") === "en"
      ? "en"
      : localStorage.getItem("prototype-language") || "en";
let theme =
  (params.get("theme") || localStorage.getItem("prototype-theme")) === "dark"
    ? "dark"
    : "light";
let categoriesExpanded = false;
const login = params.get("screen") === "login";
let scene = params.get("state") || "normal";
let page = 0,
  size = 8,
  direction = 1,
  sortKey = "",
  applied = { q: "", status: "", visibility: "" };
let editing = null,
  creating = false,
  dirty = false,
  logoRemoved = false;
const t = (key) => (copy[key] || [key, key])[language === "vi" ? 1 : 0];
const brands = [
  [
    "An Nhiên",
    "an-nhien",
    "AN",
    "ACTIVE",
    "PUBLIC",
    "2026-12-06",
    "Đồ dùng tinh giản, dành cho nhịp sống mỗi ngày.",
  ],
  [
    "Mộc Studio",
    "moc-studio",
    "m.",
    "ACTIVE",
    "PUBLIC",
    "2026-12-05",
    "Thiết kế từ vật liệu tự nhiên.",
  ],
  [
    "Northline",
    "northline",
    "N",
    "ACTIVE",
    "PRIVATE",
    "2026-12-04",
    "Everyday essentials, thoughtfully made.",
  ],
  [
    "Lụa House",
    "lua-house",
    "lụa",
    "INACTIVE",
    "PUBLIC",
    "2026-12-03",
    "Chất liệu mềm mại cho không gian sống.",
  ],
  [
    "Forma",
    "forma",
    "f",
    "ACTIVE",
    "PUBLIC",
    "2026-12-02",
    "Functional objects with a quiet point of view.",
  ],
  [
    "Terra Goods",
    "terra-goods",
    "tg",
    "INACTIVE",
    "PRIVATE",
    "2026-12-01",
    "Objects for a considered home.",
  ],
  [
    "Nếp Living",
    "nep-living",
    "nếp",
    "ACTIVE",
    "PUBLIC",
    "2026-11-30",
    "Những điều quen thuộc, được làm chỉn chu.",
  ],
  [
    "Still & Co.",
    "still-and-co",
    "s&",
    "INACTIVE",
    "PRIVATE",
    "2026-11-29",
    "Simple objects for daily rituals.",
  ],
  [
    "Sợi Collective",
    "soi-collective",
    "sợi",
    "ACTIVE",
    "PRIVATE",
    "2026-11-28",
    "Chất liệu và đường nét.",
  ],
  [
    "Eastward",
    "eastward",
    "e",
    "ACTIVE",
    "PUBLIC",
    "2026-11-27",
    "Made for the everyday.",
  ],
  [
    "Gốm Mùa",
    "gom-mua",
    "gm",
    "INACTIVE",
    "PRIVATE",
    "2026-11-26",
    "Gốm dùng trong nhà.",
  ],
  [
    "Plain Works",
    "plain-works",
    "pw",
    "ACTIVE",
    "PUBLIC",
    "2026-11-25",
    "Useful by design.",
  ],
].map((b, id) => ({
  id,
  name: b[0],
  slug: b[1],
  mark: b[2],
  status: b[3],
  visibility: b[4],
  updatedAt: `${b[5]}T08:30:00+07:00`,
  updatedBy: "demo.admin",
  description: b[6],
}));
function setTheme() {
  document.documentElement.dataset.theme = theme;
}
const options = (values, selected) =>
  values
    .map(
      ([v, k]) =>
        `<option value="${v}" ${selected === v ? "selected" : ""}>${esc(t(k))}</option>`,
    )
    .join("");
function preferences() {
  return `<div class="preferences"><label class="preference"><span class="sr-only">${t("language")}</span><select id="language"><option value="en" ${language === "en" ? "selected" : ""}>English</option><option value="vi" ${language === "vi" ? "selected" : ""}>Tiếng Việt</option></select></label><button class="button icon-button" id="theme" type="button" data-action="theme" aria-label="${t(theme === "dark" ? "toLight" : "toDark")}" title="${t(theme === "dark" ? "toLight" : "toDark")}">${icon(theme === "dark" ? "sun" : "moon")}</button></div>`;
}
function profile() {
  return `<div class="profile"><span class="avatar" aria-hidden="true">DA</span><div class="profile-copy"><strong>${t("demoName")}</strong><small>${t("administrator")}</small></div></div>`;
}
function fieldHelp(key) {
  return `<span class="field-help"><button class="help-button" type="button" data-help="${key}" aria-label="${t(`${key}HelpLabel`)}" aria-controls="${key}-tooltip" aria-expanded="false">${icon("help")}</button><span class="help-tooltip" popover="manual" role="tooltip" id="${key}-tooltip" hidden>${t(`${key}Help`)}</span></span>`;
}
function formattedUpdated(brand) {
  return new Date(brand.updatedAt).toLocaleString(
    language === "vi" ? "vi-VN" : "en-GB",
    {
      day: "numeric",
      month: "short",
      year: "numeric",
      hour: "2-digit",
      minute: "2-digit",
    },
  );
}
function brandLink(identity = false) {
  return `<a class="brand" href="index.html" aria-label="${t("return")}"><span class="brand-mark">c</span><span>Commerce${identity ? "" : `<small>Backoffice</small>`}</span>${identity ? '<span class="login-brand-label">Identity</span>' : ""}</a>`;
}
function navItem(key, i, selected = false) {
  return `<button class="nav-item" ${selected ? 'aria-current="page"' : "disabled"}>${icon(i)}${t(key)}</button>`;
}
function render() {
  setTheme();
  document.documentElement.lang = language;
  document.title = `${t(login ? "signIn" : "brands")} · Commerce — prototype`;
  document.getElementById("app").innerHTML = login
    ? renderLogin()
    : `<div class="shell"><aside class="sidebar" id="sidebar">
      <div style="display:flex;align-items:center">${brandLink()}<button class="button ghost icon-button nav-close" data-action="menu" aria-label="${t("closeMenu")}">${icon("close")}</button></div>
      <nav aria-label="Backoffice"><div class="nav-group">${navItem("home", "home")}</div>
        <div class="nav-group"><div class="nav-title">${t("catalog")}</div>
          <details class="nav-section" id="category-nav" ${categoriesExpanded ? "open" : ""}><summary class="nav-item">${icon("grid")}<span>${t("categories")}</span>${icon("down")}</summary><div class="subnav">${navItem("categoryList", "menu")}${navItem("categoryStructure", "grid")}</div></details>
          ${navItem("brands", "tag", true)}${navItem("options", "sliders")}
        </div><div class="nav-group"><div class="nav-title">${t("platform")}</div>${navItem("shops", "store")}</div>
      </nav><div class="sidebar-footer">${profile()}</div>
    </aside><div class="content"><header class="topbar">
      <button class="button icon-button mobile-menu" data-action="menu" aria-label="${t("menu")}" aria-expanded="false">${icon("menu")}</button>
      <label class="global-search">${icon("search")}<span class="sr-only">${t("backofficeFunctions")}</span><input type="search" placeholder="${t("searchFunctions")}" disabled></label>
      <div class="header-actions">${preferences()}<div class="header-profile">${profile()}</div></div>
    </header><main id="main" class="main" tabindex="-1">
      <nav class="breadcrumb" aria-label="${t("brands")}"><span>${t("catalog")}</span>${icon("chevron")}<strong aria-current="page">${t("brands")}</strong></nav>
      <div class="page-heading"><div><h1>${t("brands")}</h1><p>${t("description")}</p></div><button class="button primary" data-action="create" ${scene === "readonly" || scene === "denied" ? "disabled" : ""}>${icon("plus")}${t("newBrand")}</button></div>
      <form class="filters" id="filters">
        <label class="filter-field"><span>${t("search")}</span><span class="search">${icon("search")}<input name="q" maxlength="200" placeholder="${t("searchPlaceholder")}" value="${esc(applied.q)}"></span></label>
        <label class="filter-field"><span>${t("status")}</span><select name="status">${options(
          [
            ["", "anyStatus"],
            ["ACTIVE", "active"],
            ["INACTIVE", "inactive"],
          ],
          applied.status,
        )}</select></label><label class="filter-field"><span>${t("visibility")}</span><select name="visibility">${options(
          [
            ["", "anyVisibility"],
            ["PUBLIC", "public"],
            ["PRIVATE", "private"],
          ],
          applied.visibility,
        )}</select></label><button class="button primary" type="submit">${t("search")}</button><button class="button" type="button" data-action="clear">${t("clear")}</button></form><div id="list"></div></main></div></div>`;
  if (!login) renderList();
  document
    .querySelectorAll("[data-i]")
    .forEach((el) => (el.textContent = t(el.dataset.i)));
  const switcher = document.getElementById("switch-screen");
  switcher.textContent = t(login ? "backoffice" : "identity");
  switcher.href = `?${new URLSearchParams({ screen: login ? "brands" : "login", lang: language, theme })}`;
  document.getElementById("scene").innerHTML = options(
    login
      ? [
          ["normal", "noAuthError"],
          ["error", "authError"],
        ]
      : [
          ["normal", "normal"],
          ["loading", "loading"],
          ["empty", "empty"],
          ["error", "error"],
          ["readonly", "readonly"],
          ["denied", "denied"],
          ["validation", "validation"],
          ["conflict", "conflict"],
          ["uncertain", "uncertain"],
          ["media", "media"],
        ],
    scene,
  );
}
function filtered() {
  let result = brands.filter(
    (b) =>
      (!applied.q ||
        (b.name + " " + b.slug)
          .toLowerCase()
          .includes(applied.q.toLowerCase())) &&
      (!applied.status || b.status === applied.status) &&
      (!applied.visibility || b.visibility === applied.visibility),
  );
  if (sortKey)
    result.sort(
      (a, b) =>
        direction *
        (sortKey === "name"
          ? a.name.localeCompare(b.name, language)
          : a.updatedAt.localeCompare(b.updatedAt)),
    );
  return result;
}
function renderList() {
  const target = document.getElementById("list");
  if (scene === "denied") {
    target.innerHTML = emptyState("lock", "deniedTitle", "deniedBody");
    return;
  }
  if (scene === "error") {
    target.innerHTML = emptyState(
      "info",
      "errorTitle",
      "errorBody",
      `<button class="button" data-action="retry">${t("retry")}</button>`,
    );
    return;
  }
  const all = scene === "empty" ? [] : filtered();
  page = Math.min(page, Math.max(0, Math.ceil(all.length / size) - 1));
  if (!all.length && scene !== "loading") {
    target.innerHTML = emptyState(
      "search",
      "emptyTitle",
      "emptyBody",
      `<button class="button" data-action="clear">${t("clear")}</button>`,
    );
    return;
  }
  const sortHeader = (key, label) =>
    `<th scope="col" ${key === "updated" ? 'class="updated-column"' : ""} aria-sort="${sortKey === key ? (direction === 1 ? "ascending" : "descending") : "none"}"><button data-sort="${key}">${t(label)}${icon(sortKey === key ? "arrow" : "sort")}</button></th>`;
  target.innerHTML = `${scene === "readonly" ? `<div class="notice" style="margin-bottom:18px">${icon("lock")}${t("readOnly")}</div>` : ""}<div class="table-frame" tabindex="0" role="region" aria-label="${t("brands")}"><table aria-busy="${scene === "loading"}"><caption class="sr-only">${t("brands")} — ${t("prototype")}</caption><thead><tr>${sortHeader("name", "name")}<th scope="col">${t("status")}</th><th scope="col">${t("visibility")}</th>${sortHeader("updated", "updated")}<th scope="col"><span class="sr-only">${t("actions")}</span></th></tr></thead><tbody>${
    scene === "loading"
      ? Array.from(
          { length: 6 },
          () =>
            '<tr><td><div class="skeleton"></div><div class="skeleton short"></div></td><td><div class="skeleton"></div></td><td><div class="skeleton"></div></td><td class="updated-column"><div class="skeleton"></div></td><td></td></tr>',
        ).join("")
      : all
          .slice(page * size, page * size + size)
          .map(
            (b) =>
              `<tr><td><div class="brand-cell"><span class="logo-tile" aria-hidden="true">${esc(b.mark)}</span><div><div class="brand-name">${esc(b.name)}</div><div class="slug">${esc(b.slug)}</div></div></div></td><td><span class="status ${b.status === "ACTIVE" ? "active" : ""}">${t(b.status.toLowerCase())}</span></td><td><span class="visibility">${icon(b.visibility === "PUBLIC" ? "globe" : "lock")}${t(b.visibility.toLowerCase())}</span></td><td class="date updated-column"><time datetime="${b.updatedAt}">${formattedUpdated(b)}</time><span class="audit-actor">${t("updatedBy")}: ${esc(b.updatedBy)}</span></td><td><div class="row-actions"><button class="button icon-button" data-edit="${b.id}" aria-label="${t("edit")} ${esc(b.name)}" title="${t("edit")} ${esc(b.name)}" ${scene === "readonly" ? "disabled" : ""}>${icon("pencil")}</button><button class="button icon-button danger" data-delete="${b.id}" aria-label="${t("delete")} ${esc(b.name)}" title="${t("delete")} ${esc(b.name)}" ${scene === "readonly" ? "disabled" : ""}>${icon("trash")}</button></div></td></tr>`,
          )
          .join("")
  }</tbody></table></div><div class="pagination"><span>${scene === "loading" ? t("loading") : language === "vi" ? `${page * size + 1}–${Math.min((page + 1) * size, all.length)} trong ${all.length} thương hiệu` : `${page * size + 1}–${Math.min((page + 1) * size, all.length)} of ${all.length} brands`}</span><div class="page-controls"><label><span class="sr-only">${t("rows")}</span><select id="page-size">${[8, 12].map((n) => `<option ${size === n ? "selected" : ""}>${n}</option>`).join("")}</select></label><button class="button icon-button" data-action="prev" aria-label="${t("previous")}" ${page === 0 || scene === "loading" ? "disabled" : ""}>${icon("left")}</button><span class="page-number">${page + 1} / ${Math.max(1, Math.ceil(all.length / size))}</span><button class="button icon-button" data-action="next" aria-label="${t("next")}" ${(page + 1) * size >= all.length || scene === "loading" ? "disabled" : ""}>${icon("chevron")}</button></div></div>`;
}
function emptyState(i, title, body, action = "") {
  return `<div class="table-frame"><div class="empty-state">${icon(i)}<h2>${t(title)}</h2><p>${t(body)}</p>${action}</div></div>`;
}
function renderLogin() {
  return `<div class="login-shell"><header class="login-top">${brandLink(true)}${preferences()}</header>
    <div class="login-layout"><aside class="login-workspace" aria-hidden="true">
      <div class="workspace-caption">${icon("store")}<span>Commerce Backoffice</span></div>
      <div class="workspace-preview"><img class="workspace-light" src="screenshots/brands-desktop-light.png" alt="" loading="lazy" width="1440" height="1000"><img class="workspace-dark" src="screenshots/brands-desktop-dark-vi.png" alt="" loading="lazy" width="1440" height="1000"></div>
    </aside><main class="login-main" id="main" tabindex="-1"><div class="login-heading"><h1>${t("signIn")}</h1><p>${t("signInDescription")}</p></div><div id="login-error" class="notice error" role="alert" ${scene === "error" ? "" : "hidden"}>${icon("info")}<span>${t("loginError")}</span></div><form class="login-form" id="login-form"><div class="field"><label for="username">${t("username")} <span class="required" aria-hidden="true">*</span></label><input class="control" id="username" name="username" autocomplete="off" placeholder="demo.admin" required></div><div class="field"><label for="password">${t("password")} <span class="required" aria-hidden="true">*</span></label><input class="control" id="password" name="password" type="password" autocomplete="off" placeholder="••••••••••" required></div><button class="button primary" type="submit">${t("submit")}${icon("chevron")}</button><p class="preview-note">${t("loginNote")}</p></form></main></div><footer class="login-footer">Commerce Identity</footer></div>`;
}
function openEditor(brand) {
  creating = !brand;
  editing = brand
    ? { ...brand }
    : {
        name: "",
        slug: "",
        description: "",
        status: "INACTIVE",
        visibility: "PRIVATE",
        mark: "",
      };
  dirty = false;
  logoRemoved = false;
  const dialog = document.getElementById("editor");
  dialog.innerHTML = `<header class="drawer-head"><div><h2 id="editor-title">${t(creating ? "createTitle" : "editTitle")}</h2><p>${t("editorSubtitle")}</p></div><button class="button ghost icon-button" data-action="close" aria-label="${t("close")}">${icon("close")}</button></header><form id="editor-form" novalidate class="editor-body"><div id="editor-feedback" tabindex="-1"></div><section class="form-section"><h3>${t("details")}</h3><div class="field"><label for="brand-name">${t("name")} <span class="required" aria-hidden="true">*</span></label><input class="control" id="brand-name" name="name" value="${esc(editing.name)}" required aria-describedby="name-help"><p class="help" id="name-help">${t("nameHelp")}</p><p class="field-error" id="name-error" hidden></p></div><div class="field"><div class="label-row"><label for="brand-slug">${t("slug")} ${creating ? "" : `<span class="required" aria-hidden="true">*</span>`}</label><button class="text-button" type="button" data-action="slug">${t("regenerate")}</button></div><input class="control" id="brand-slug" name="slug" maxlength="100" value="${esc(editing.slug)}" aria-describedby="slug-help" ${creating ? "" : "required"}><p class="help" id="slug-help">${t(creating ? "slugCreate" : "slugEdit")}</p><p class="field-error" id="slug-error" hidden></p></div><div class="field"><label for="brand-description">${t("descriptionField")}</label><textarea class="control" id="brand-description" name="description" maxlength="4000" aria-describedby="description-help">${esc(editing.description)}</textarea><p class="help" id="description-help"></p></div></section><section class="form-section"><h3>${t("availability")}</h3><div class="two-fields"><div class="field"><div class="field-label-row"><label for="brand-status">${t("status")}</label>${fieldHelp("status")}</div><select class="control" id="brand-status" name="status">${options(
    [
      ["INACTIVE", "inactive"],
      ["ACTIVE", "active"],
    ],
    editing.status,
  )}</select></div><div class="field" style="margin-top:0"><div class="field-label-row"><label for="brand-visibility">${t("visibility")}</label>${fieldHelp("visibility")}</div><select class="control" id="brand-visibility" name="visibility">${options(
    [
      ["PRIVATE", "private"],
      ["PUBLIC", "public"],
    ],
    editing.visibility,
  )}</select></div></div></section><section class="form-section"><h3>${t("logo")}</h3><div class="logo-editor"><div class="logo-preview" id="logo-preview" role="img" aria-label="${t("logo")}">${creating ? icon("image") : esc(editing.mark)}</div><div class="logo-tools"><label class="field-label" for="logo-file">${t("choose")}</label><input class="file-input" type="file" id="logo-file" accept="image/jpeg,image/png" aria-describedby="logo-help" ${scene === "media" ? "disabled" : ""}><p class="help" id="logo-help">${t("logoHelp")}</p>${creating ? "" : `<div><button type="button" class="text-button" data-action="remove-logo">${t("remove")}</button></div>`}</div></div><div id="logo-feedback" class="help" role="status" style="margin-top:12px">${scene === "media" ? t("mediaUnavailable") : ""}</div></section>${creating ? "" : `<section class="form-section"><h3>${t("history")}</h3><div class="audit"><span>${t("updated")}: ${formattedUpdated(brand)}</span><span>${t("updatedBy")}: ${esc(brand.updatedBy)} · version 3</span></div></section>`}</form><footer class="editor-footer"><span class="help" id="draft-status">${t("noChanges")}</span><div class="button-group"><button class="button" data-action="close">${t("cancel")}</button><button class="button primary" type="submit" form="editor-form" id="save">${t("save")}</button></div></footer>`;
  if (!dialog.open) dialog.showModal();
  updateDescriptionCount();
  if (["conflict", "uncertain"].includes(scene)) showRecovery();
  if (scene === "validation") {
    document.getElementById("brand-name").value = "";
    validate();
  }
  requestAnimationFrame(() => document.getElementById("brand-name").focus());
}
function showRecovery() {
  const conflict = scene === "conflict";
  document.getElementById("editor-feedback").innerHTML =
    `<div class="notice warning" role="alert" style="margin-bottom:22px">${icon("info")}<div><strong>${t(conflict ? "conflictTitle" : "uncertainTitle")}</strong><p>${t(conflict ? "conflictBody" : creating ? "uncertainCreate" : "uncertainBody")}</p>${conflict ? `<div class="comparison"><div><span>${t("latest")}</span><strong>${esc(editing.name)} Studio</strong></div><div><span>${t("draft")}</span><strong>${esc(editing.name)}</strong></div></div>` : ""}<button class="button" type="button" data-action="review">${t(conflict ? "reviewLatest" : "check")}</button></div></div>`;
  document.getElementById("save").disabled = true;
}
function markDirty() {
  dirty = true;
  document.getElementById("draft-status").textContent = t("unsaved");
}
function updateDescriptionCount() {
  const input = document.getElementById("brand-description");
  document.getElementById("description-help").textContent =
    `${input.value.length}/${input.maxLength} ${t("chars")}`;
}
function validate() {
  let valid = true;
  for (const [name, condition, key] of [
    [
      "name",
      (v) =>
        [...v.trim().normalize("NFC")].length > 0 &&
        [...v.trim().normalize("NFC")].length <= 100,
      "nameInvalid",
    ],
    [
      "slug",
      (v) =>
        (creating && !v.trim()) ||
        (v.length <= 100 && /^[a-z0-9]+(?:-[a-z0-9]+)*$/.test(v)),
      "slugInvalid",
    ],
  ]) {
    const input = document.getElementById(`brand-${name}`);
    const error = document.getElementById(`${name}-error`);
    const ok = condition(input.value);
    input.setAttribute("aria-invalid", String(!ok));
    input.setAttribute(
      "aria-describedby",
      `${name}-help${ok ? "" : ` ${name}-error`}`,
    );
    error.hidden = ok;
    error.textContent = t(key);
    valid = valid && ok;
  }
  return valid;
}
function confirmClose() {
  if (!dirty) {
    document.getElementById("editor").close();
    return;
  }
  const d = document.getElementById("confirm");
  d.innerHTML = `<h2 id="confirm-title">${t("discardTitle")}</h2><p>${t("discardBody")}</p><div class="button-group"><button class="button" data-action="continue">${t("continue")}</button><button class="button primary" data-action="discard">${t("discard")}</button></div>`;
  d.showModal();
}
document.addEventListener("change", (event) => {
  if (event.target.id === "language") {
    const wasOpen = document.getElementById("editor").open;
    if (wasOpen) {
      announce(t("discardBody"));
      event.target.value = language;
      return;
    }
    language = event.target.value;
    localStorage.setItem("prototype-language", language);
    render();
  }
  if (event.target.id === "scene") {
    scene = event.target.value;
    document.getElementById("editor").close();
    render();
    if (["validation", "conflict", "uncertain", "media"].includes(scene))
      openEditor(brands[0]);
  }
  if (event.target.id === "page-size") {
    size = Number(event.target.value);
    page = 0;
    renderList();
  }
  if (event.target.id === "logo-file") {
    const file = event.target.files[0];
    if (!file) return;
    document.getElementById("logo-feedback").textContent = ![
      "image/jpeg",
      "image/png",
    ].includes(file.type)
      ? t("logoHelp")
      : file.size > 5 * 1024 * 1024
        ? t("logoHelp")
        : t("selectedFile");
    markDirty();
  }
});
document.addEventListener("input", (event) => {
  if (event.target.closest("#editor-form") && event.target.id !== "logo-file") {
    markDirty();
    if (event.target.id === "brand-description") updateDescriptionCount();
  }
});
document.addEventListener("submit", (event) => {
  event.preventDefault();
  if (event.target.id === "filters") {
    applied = Object.fromEntries(new FormData(event.target));
    page = 0;
    renderList();
    announce(t("applied"));
  }
  if (event.target.id === "editor-form") {
    if (validate()) {
      document.getElementById("editor-feedback").innerHTML =
        `<div class="notice" role="status" style="margin-bottom:22px">${icon("info")}${t("previewOnly")}</div>`;
    } else {
      document.querySelector('#editor-form [aria-invalid="true"]').focus();
    }
  }
  if (event.target.id === "login-form") {
    document.getElementById("password").value = "";
    document.getElementById("login-error").hidden = false;
  }
});
document.addEventListener("click", (event) => {
  const button = event.target.closest("button");
  if (!button) return;
  if (button.dataset.help) {
    const pin = button.dataset.pinned !== "true";
    setHelp(button, pin);
    button.dataset.pinned = String(pin);
    return;
  }
  if (button.dataset.edit !== undefined)
    openEditor(brands[Number(button.dataset.edit)]);
  if (button.dataset.delete !== undefined) {
    const b = brands[Number(button.dataset.delete)];
    const d = document.getElementById("confirm");
    d.innerHTML = `<h2 id="confirm-title">${t("deleteTitle")}</h2><p><strong>${esc(b.name)}</strong></p><p>${t("deleteBody")}</p><div class="button-group"><button class="button" data-action="continue">${t("cancel")}</button><button class="button danger" data-action="demo-delete">${t("delete")}</button></div>`;
    d.showModal();
  }
  if (button.dataset.sort) {
    direction = sortKey === button.dataset.sort ? -direction : 1;
    sortKey = button.dataset.sort;
    renderList();
  }
  switch (button.dataset.action) {
    case "theme":
      theme = theme === "dark" ? "light" : "dark";
      localStorage.setItem("prototype-theme", theme);
      setTheme();
      button.innerHTML = icon(theme === "dark" ? "sun" : "moon");
      button.title = t(theme === "dark" ? "toLight" : "toDark");
      button.setAttribute("aria-label", button.title);
      document.getElementById("switch-screen").href =
        `?${new URLSearchParams({ screen: login ? "brands" : "login", lang: language, theme })}`;
      break;
    case "create":
      openEditor();
      break;
    case "close":
      confirmClose();
      break;
    case "continue":
      document.getElementById("confirm").close();
      break;
    case "discard":
      document.getElementById("confirm").close();
      document.getElementById("editor").close();
      break;
    case "demo-delete":
      document.getElementById("confirm").close();
      announce(t("previewOnly"));
      break;
    case "clear":
      applied = { q: "", status: "", visibility: "" };
      page = 0;
      scene = "normal";
      render();
      break;
    case "retry":
      scene = "normal";
      render();
      break;
    case "prev":
      page--;
      renderList();
      break;
    case "next":
      page++;
      renderList();
      break;
    case "menu": {
      const open = document.getElementById("sidebar").classList.toggle("open");
      document
        .querySelector(".mobile-menu")
        .setAttribute("aria-expanded", String(open));
      if (open) document.querySelector(".nav-close").focus();
      else document.querySelector(".mobile-menu").focus();
      break;
    }
    case "slug": {
      const input = document.getElementById("brand-slug");
      input.value = document
        .getElementById("brand-name")
        .value.toLowerCase()
        .normalize("NFD")
        .replace(/[\u0300-\u036f]/g, "")
        .replace(/đ/g, "d")
        .replace(/[^a-z0-9]+/g, "-")
        .replace(/^-|-$/g, "")
        .slice(0, 100)
        .replace(/-$/, "");
      markDirty();
      announce(t("slugCreate"));
      break;
    }
    case "remove-logo":
      logoRemoved = !logoRemoved;
      document.getElementById("logo-preview").innerHTML = logoRemoved
        ? icon("image")
        : esc(editing.mark);
      button.textContent = t(logoRemoved ? "keep" : "remove");
      document.getElementById("logo-feedback").textContent = logoRemoved
        ? t("removal")
        : "";
      markDirty();
      break;
    case "review":
      document
        .getElementById("editor-feedback")
        .insertAdjacentHTML(
          "beforeend",
          `<p class="help" role="status" style="margin-bottom:16px">${t(scene === "conflict" ? "previewOnly" : "stillUncertain")}</p>`,
        );
      break;
  }
});
const helpCloseTimers = new WeakMap();
function setHelp(button, open) {
  clearTimeout(helpCloseTimers.get(button));
  const tooltip = button.closest(".field-help").querySelector("[role=tooltip]");
  button.setAttribute("aria-expanded", String(open));
  if (open) {
    tooltip.hidden = false;
    if (!tooltip.matches(":popover-open")) tooltip.showPopover();
    const anchor = button.getBoundingClientRect();
    const popup = tooltip.getBoundingClientRect();
    tooltip.style.left = `${Math.max(16, Math.min(anchor.left, innerWidth - popup.width - 16))}px`;
    const above = anchor.top - popup.height - 8;
    const top = above >= 16 ? above : anchor.bottom + 8;
    tooltip.style.top = `${Math.max(16, Math.min(top, innerHeight - popup.height - 16))}px`;
    button.setAttribute("aria-describedby", tooltip.id);
  } else {
    if (tooltip.matches(":popover-open")) tooltip.hidePopover();
    tooltip.hidden = true;
    button.removeAttribute("aria-describedby");
    button.dataset.pinned = "false";
  }
}
document.addEventListener("pointerover", (event) => {
  const wrapper = event.target.closest(".field-help");
  if (!wrapper || wrapper.contains(event.relatedTarget)) return;
  setHelp(wrapper.querySelector("button"), true);
});
document.addEventListener("pointerout", (event) => {
  const wrapper = event.target.closest(".field-help");
  if (!wrapper || wrapper.contains(event.relatedTarget)) return;
  const button = wrapper.querySelector("button");
  if (button.dataset.pinned !== "true" && button !== document.activeElement)
    helpCloseTimers.set(
      button,
      setTimeout(() => setHelp(button, false), 180),
    );
});
document.addEventListener("focusin", (event) => {
  if (event.target.matches("[data-help]")) setHelp(event.target, true);
});
document.addEventListener("focusout", (event) => {
  if (
    event.target.matches("[data-help]") &&
    event.target.dataset.pinned !== "true"
  )
    setHelp(event.target, false);
});
document.addEventListener(
  "keydown",
  (event) => {
    if (event.key !== "Escape") return;
    const buttons = document.querySelectorAll(
      '[data-help][aria-expanded="true"]',
    );
    if (!buttons.length) return;
    event.preventDefault();
    event.stopPropagation();
    buttons.forEach((button) => setHelp(button, false));
  },
  true,
);
document.addEventListener(
  "toggle",
  (event) => {
    if (event.target.id === "category-nav")
      categoriesExpanded = event.target.open;
  },
  true,
);

const editorDialog = document.getElementById("editor");
editorDialog.addEventListener(
  "scroll",
  () => {
    editorDialog
      .querySelectorAll('[data-help][aria-expanded="true"]')
      .forEach((button) => setHelp(button, true));
  },
  true,
);
window.addEventListener("resize", () => {
  editorDialog
    .querySelectorAll('[data-help][aria-expanded="true"]')
    .forEach((button) => setHelp(button, true));
});
let backdropPressed = false;
function onEditorBackdrop(event) {
  const rect = editorDialog.getBoundingClientRect();
  return (
    event.target === editorDialog &&
    (event.clientX < rect.left ||
      event.clientX > rect.right ||
      event.clientY < rect.top ||
      event.clientY > rect.bottom)
  );
}
editorDialog.addEventListener("pointerdown", (event) => {
  backdropPressed = onEditorBackdrop(event);
});
editorDialog.addEventListener("click", (event) => {
  if (backdropPressed && onEditorBackdrop(event)) confirmClose();
  backdropPressed = false;
});
document.getElementById("editor").addEventListener("cancel", (event) => {
  event.preventDefault();
  confirmClose();
});
document.addEventListener("keydown", (event) => {
  if (
    event.key === "Escape" &&
    document.getElementById("sidebar")?.classList.contains("open")
  ) {
    document.getElementById("sidebar").classList.remove("open");
    document
      .querySelector(".mobile-menu")
      .setAttribute("aria-expanded", "false");
    document.querySelector(".mobile-menu").focus();
  }
});
function announce(message) {
  document.getElementById("announcement").textContent = message;
}
render();
if (!login && ["validation", "conflict", "uncertain", "media"].includes(scene))
  openEditor(brands[0]);
