"use client";

// CSS follows the device preference until the reader chooses a theme.
// The cookie lets Next render that choice before the next page is painted.
export function ThemeToggle() {
  function toggle() {
    const root = document.documentElement;
    const dark = root.dataset.theme ? root.dataset.theme === "dark" : matchMedia("(prefers-color-scheme: dark)").matches;
    const theme = dark ? "light" : "dark";
    root.dataset.theme = theme;
    document.cookie = `bazar-theme=${theme}; Path=/; Max-Age=31536000; SameSite=Lax`;
  }
  return <button type="button" className="theme-toggle" onClick={toggle} aria-label="Switch between light and dark mode">
    <span aria-hidden="true">◐</span> Theme
  </button>;
}
