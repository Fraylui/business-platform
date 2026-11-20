import type { MetadataRoute } from "next";
import { platformName } from "@/lib/platform";

/** Lets a business add the system to the home screen, which iPhone requires before it shows notifications. */
export default function manifest(): MetadataRoute.Manifest {
  return {
    name: platformName || "Mostrador de venta",
    short_name: platformName || "Mostrador",
    start_url: "/inicio",
    display: "standalone",
    background_color: "#f8f9fa",
    theme_color: "#f8f9fa",
    icons: [{ src: "/icon.svg", sizes: "any", type: "image/svg+xml" }],
  };
}
