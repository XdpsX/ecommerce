import { notFound } from "next/navigation";
import { categories, rooms } from "./content";
export function Inspiration({
  root,
  route,
  id,
  room,
}: {
  root: string;
  route: string;
  id?: string;
  room: string | null;
}) {
  const en = root === "/en";
  const local = (names: string[]) => names[Number(en)];
  const groups = { rooms, categories };
  const title = (key: string) =>
    key === "rooms"
      ? en
        ? "Rooms"
        : "Không gian"
      : en
        ? "Categories"
        : "Danh mục";
  const cards = (key: keyof typeof groups, ids?: string[]) => (
    <div className={"grid " + (key === "rooms" ? "three" : "")}>
      {groups[key]
        .filter((i) => !ids || ids.includes(i.id))
        .map((item) => (
          <a
            className="card"
            key={item.id}
            href={root + "/" + key + "/" + item.id}
          >
            <div>
              <img src={"/images/" + item.id + ".jpg"} alt="" />
            </div>
            {local(item.name)} ↗
          </a>
        ))}
    </div>
  );
  const key = route === "rooms" ? "rooms" : "categories";
  if (route && !id)
    return (
      <>
        <h1>{title(key)}</h1>
        {cards(key)}
      </>
    );
  const item = route
    ? groups[key].find((i) => i.id === id)
    : (rooms.find((i) => i.id === room) ?? rooms[0]);
  if (!item) notFound();
  const index = rooms.findIndex((i) => i.id === item.id);
  const step = (n: number) => (
    <a
      aria-label={
        n === 1
          ? en
            ? "Next slide"
            : "Ảnh tiếp"
          : en
            ? "Previous slide"
            : "Ảnh trước"
      }
      href={"?room=" + rooms[(index + n + rooms.length) % rooms.length].id}
    >
      →
    </a>
  );
  const section = (k: keyof typeof groups) => (
    <section>
      <div className="row">
        <h2>{title(k)}</h2>
        <a href={root + "/" + k}>{en ? "View all" : "Xem tất cả"} →</a>
      </div>
      {cards(k)}
    </section>
  );
  return (
    <>
      <div className="hero">
        <img src={"/images/" + item.id + ".jpg"} alt="" fetchPriority="high" />
        <div className="copy">
          <span>
            {route
              ? title(key)
              : (en ? "Collection / " : "Bộ sưu tập / ") + local(item.name)}
          </span>
          <h1>{local(!route ? rooms[index].title : item.name)}</h1>
          <p>{local(item.intro)}</p>
          <a
            className="button"
            href={
              root +
              "/products" +
              (route === "categories"
                ? "?q=" + encodeURIComponent(local(item.name))
                : "")
            }
          >
            {en ? "Browse products" : "Xem sản phẩm"} →
          </a>
        </div>
        {!route && (
          <div className="controls">
            {step(-1)}
            <span>
              0{index + 1} / 0{rooms.length}
            </span>
            {step(1)}
          </div>
        )}
      </div>
      {!route ? (
        <>
          {section("categories")}
          {section("rooms")}
        </>
      ) : index >= 0 ? (
        cards("categories", rooms[index].categories)
      ) : null}
    </>
  );
}

export function InspirationMatches({ root, q }: { root: string; q: string }) {
  const normalize = (s: string) =>
    s
      .toLowerCase()
      .normalize("NFD")
      .replace(/\p{M}/gu, "")
      .replaceAll("đ", "d");
  const query = normalize(q);
  const matches = [...rooms, ...categories].filter((item) =>
    item.name.some((name) => normalize(name).includes(query)),
  );
  if (!matches.length) return null;
  return (
    <section>
      <h2>{root === "/en" ? "Inspiration" : "Cảm hứng"}</h2>
      <div className="choices">
        {matches.map((item) => (
          <a
            key={item.id}
            href={
              root +
              ("categories" in item ? "/rooms/" : "/categories/") +
              item.id
            }
          >
            {item.name[Number(root === "/en")]}
          </a>
        ))}
      </div>
    </section>
  );
}
