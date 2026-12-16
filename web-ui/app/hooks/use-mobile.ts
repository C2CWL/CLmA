import { useEffect, useState } from "react";

const MOBILE_BREAKPOINT = 768;

/** True when the viewport is narrower than 768px. False during the first render. */
export function useIsMobile() {
  const [mobile, setMobile] = useState<boolean | undefined>(undefined);

  useEffect(() => {
    const query = window.matchMedia("(max-width: " + (MOBILE_BREAKPOINT - 1) + "px)");
    const update = () => setMobile(window.innerWidth < MOBILE_BREAKPOINT);
    query.addEventListener("change", update);
    update();
    return () => query.removeEventListener("change", update);
  }, []);

  return Boolean(mobile);
}
