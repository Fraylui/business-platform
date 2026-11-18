import type { Metadata, Viewport } from "next";
import { Big_Shoulders, Onest, Spline_Sans_Mono } from "next/font/google";
import "./globals.css";

const body = Onest({ subsets: ["latin"], variable: "--font-body", display: "swap" });
const sign = Big_Shoulders({ subsets: ["latin"], variable: "--font-sign", display: "swap" });
const receipt = Spline_Sans_Mono({ subsets: ["latin"], variable: "--font-receipt", display: "swap" });

export const metadata: Metadata = {
  title: "Mostrador de venta",
  description: "Prototipo de la pantalla de venta para negocios del Perú.",
};

export const viewport: Viewport = {
  width: "device-width",
  initialScale: 1,
  viewportFit: "cover",
  themeColor: [
    { media: "(prefers-color-scheme: light)", color: "#ebe3d3" },
    { media: "(prefers-color-scheme: dark)", color: "#1b1711" },
  ],
};

export default function RootLayout({ children }: { children: React.ReactNode }) {
  return (
    <html lang="es-PE" className={`${body.variable} ${sign.variable} ${receipt.variable}`}>
      <body className="min-h-dvh antialiased">{children}</body>
    </html>
  );
}
