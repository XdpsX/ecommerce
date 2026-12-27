import { notFound } from "next/navigation";

export type Shop = { id: string; name: string; description: string | null };
export type Card = {
  id: string;
  shopId: string;
  shopName: string;
  name: string;
  price: string | null;
  cover: string | null;
  available: boolean;
};
export type Page<T> = { items: T[]; hasNext: boolean };
export type Listing = { shop: Shop | null; products: Page<Card> };
export type Detail = {
  shop: Shop;
  name: string;
  description: string | null;
  gallery: string[];
  variants: {
    id: string;
    label: string | null;
    available: boolean;
    price: string;
    imageIndex: number | null;
  }[];
};

export async function read<T>(path: string): Promise<T | null> {
  const origin = new URL(
    process.env.STOREFRONT_BFF_URL ?? "http://127.0.0.1:8182",
  ).origin;
  const response = await fetch(origin + "/api/storefront/" + path, {
    cache: "no-store",
    redirect: "error",
    signal: AbortSignal.timeout(5000),
  }).catch(() => null);
  if (response?.status === 404) notFound();
  if (!response?.ok) return null;
  return response.json().catch(() => null);
}
export function money(price: string, en: boolean) {
  return new Intl.NumberFormat(en ? "en-US" : "vi-VN", {
    style: "currency",
    currency: "VND",
  }).format(BigInt(price));
}
export function imageUrl(value: string | null | undefined) {
  return value?.startsWith("https://res.cloudinary.com/") ? value : undefined;
}
export function pageNumber(value: string) {
  const n = Number(value);
  return Number.isInteger(n) && n > 0 && n <= 2147483647 ? n : 0;
}
