import { useEffect, useState } from "react";
import { PRODUCT_NAME } from "../product";
import ui from "./ui.module.css";

/** Shares the front page. The link says nothing about who sent it. */
export function Invite() {
  const [said, setSaid] = useState<string>();
  useEffect(() => {
    if (!said) return;
    const timer = setTimeout(() => setSaid(undefined), 4000);
    return () => clearTimeout(timer);
  }, [said]);

  const invite = async () => {
    const url = `${location.origin}/`;
    // Phones have a good share sheet. On a computer, a copied link is quicker.
    if (matchMedia("(pointer: coarse)").matches && navigator.share) {
      // Closing the share sheet counts as an error, and needs no answer.
      await navigator.share({ title: PRODUCT_NAME, url }).catch(() => {});
      return;
    }
    await navigator.clipboard.writeText(url).then(
      () => setSaid("Link copied"),
      () => setSaid(`Copy this: ${url}`),
    );
  };
  return (
    <>
      <button type="button" className={ui.plain} onClick={invite}>
        Invite people
      </button>
      <span role="status">{said}</span>
    </>
  );
}
