import { useEffect, useState } from "react";

/**
 * The height above an on-screen keyboard. Safari on iPhone draws its keyboard over the page without
 * resizing it, which would hide the message field.
 */
export function useVisibleHeight(): string {
  const [height, setHeight] = useState("100dvh");
  useEffect(() => {
    const view = window.visualViewport;
    if (!view) return;
    const update = () => {
      const covered = window.innerHeight - view.height > 100 && view.scale === 1;
      setHeight(covered ? `${view.height}px` : "100dvh");
      if (covered) window.scrollTo(0, 0);
    };
    view.addEventListener("resize", update);
    return () => view.removeEventListener("resize", update);
  }, []);
  return height;
}
