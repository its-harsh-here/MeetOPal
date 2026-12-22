import { Link } from "react-router";
import { useTheme } from "../state/theme";
import styles from "./footer.module.css";
import ui from "./ui.module.css";

export function Footer() {
  const [theme, toggle] = useTheme();
  return (
    <footer className={styles.footer}>
      <Link to="/privacy">Privacy</Link>
      <Link to="/rules">Rules</Link>
      <button type="button" className={ui.link} onClick={toggle}>
        {theme === "dark" ? "Use light colours" : "Use dark colours"}
      </button>
    </footer>
  );
}
