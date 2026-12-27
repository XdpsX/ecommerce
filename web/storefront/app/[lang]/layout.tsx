import { CartProvider } from "../../cart";
import { notFound } from "next/navigation";
import "../../store.css";
export const metadata = {
  title: { template: "%s · Nếp", default: "Nếp" },
  robots: { index: false, follow: false },
};
export default async function Layout({
  children,
  params,
}: {
  children: React.ReactNode;
  params: Promise<{ lang: string }>;
}) {
  const { lang } = await params;
  if (lang !== "vi" && lang !== "en") notFound();
  return (
    <html lang={lang}>
      <body>
        <CartProvider en={lang === "en"}>{children}</CartProvider>
      </body>
    </html>
  );
}
