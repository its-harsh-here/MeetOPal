import { useEffect, useRef } from "react";
import { Creature } from "../art/creatures";
import { newGame, step, swayed } from "./fireflies";
import { keepBest, useCollection } from "./grove";
import styles from "./play.module.css";

const KEY_SPEED = 0.95;
const FOLLOW = 13;

/** Catch falling fireflies while you wait. It stops by itself when somebody is found. */
export function FireflyGame({
  kind,
  onScore,
}: {
  kind: string;
  onScore: (score: number, run: number) => void;
}) {
  const box = useRef<HTMLDivElement>(null);
  const canvas = useRef<HTMLCanvasElement>(null);
  const player = useRef<HTMLDivElement>(null);
  const report = useRef(onScore);
  report.current = onScore;

  useEffect(() => {
    const area = box.current;
    const surface = canvas.current;
    const body = player.current;
    const paint = surface?.getContext("2d");
    if (!area || !surface || !body || !paint) return;

    const colours = getComputedStyle(area);
    const bone = colours.getPropertyValue("--bone").trim();
    const gold = colours.getPropertyValue("--terracotta-light").trim();
    const font = colours.getPropertyValue("--font-display");
    let width = 0;
    let height = 0;
    let size = 0;
    const resize = () => {
      const scale = Math.min(devicePixelRatio || 1, 2);
      width = area.clientWidth;
      height = area.clientHeight;
      size = Math.max(96, Math.min(170, width * 0.16));
      surface.width = width * scale;
      surface.height = height * scale;
      paint.setTransform(scale, 0, 0, scale, 0, 0);
      body.style.width = `${size}px`;
    };
    resize();
    const observer = new ResizeObserver(resize);
    observer.observe(area);

    let game = newGame();
    let creature = 0.22;
    let target = creature;
    const held = new Set<string>();
    const point = (event: PointerEvent) => {
      const { left } = area.getBoundingClientRect();
      target = Math.max(0.05, Math.min(0.95, (event.clientX - left) / width));
    };
    const press = (event: KeyboardEvent) => {
      if (event.key !== "ArrowLeft" && event.key !== "ArrowRight") return;
      event.preventDefault();
      held.add(event.key);
    };
    const release = (event: KeyboardEvent) => held.delete(event.key);
    const letGo = () => held.clear();
    window.addEventListener("pointermove", point, { passive: true });
    window.addEventListener("pointerdown", point, { passive: true });
    window.addEventListener("keydown", press);
    window.addEventListener("keyup", release);
    window.addEventListener("blur", letGo);

    const glow = (x: number, y: number, radius: number, colour: string) => {
      const light = paint.createRadialGradient(x, y, 0, x, y, radius * 4);
      light.addColorStop(0, `${colour}aa`);
      light.addColorStop(1, `${colour}00`);
      paint.fillStyle = light;
      paint.fillRect(x - radius * 4, y - radius * 4, radius * 8, radius * 8);
      paint.fillStyle = colour;
      paint.beginPath();
      paint.arc(x, y, radius, 0, Math.PI * 2);
      paint.fill();
    };

    let before = performance.now();
    let frame = requestAnimationFrame(function draw(now) {
      const dt = Math.min((now - before) / 1000, 0.05);
      before = now;
      const pull = Number(held.has("ArrowRight")) - Number(held.has("ArrowLeft"));
      if (pull) target = Math.max(0.05, Math.min(0.95, target + pull * KEY_SPEED * dt));
      const speed = (target - creature) * Math.min(1, FOLLOW * dt);
      creature += speed;
      const lean = Math.max(-14, Math.min(14, (speed / Math.max(dt, 0.001)) * 9));
      body.style.transform = `translateX(${creature * width - size / 2}px) rotate(${lean}deg)`;

      const last = game;
      game = step(game, dt, creature, (size * 0.52) / width, Math.random);
      if (game.score !== last.score || game.run !== last.run) {
        report.current(game.score, game.run);
        keepBest(game.score);
      }
      paint.clearRect(0, 0, width, height);
      for (const fly of game.flies) {
        const flicker = 1 + Math.sin(fly.phase * 3) * 0.14;
        const radius = (fly.golden ? 7.5 : 4.5) * flicker;
        glow(swayed(fly) * width, fly.y * height, radius, fly.golden ? gold : bone);
      }
      paint.textAlign = "center";
      paint.font = `800 26px ${font}`;
      for (const pop of game.pops) {
        paint.globalAlpha = 1 - pop.age / 0.7;
        paint.fillStyle = pop.points >= 5 ? gold : bone;
        paint.fillText(`+${pop.points}`, pop.x * width, (pop.y - 0.12 - pop.age * 0.12) * height);
      }
      paint.globalAlpha = 1;
      frame = requestAnimationFrame(draw);
    });

    return () => {
      cancelAnimationFrame(frame);
      observer.disconnect();
      window.removeEventListener("pointermove", point);
      window.removeEventListener("pointerdown", point);
      window.removeEventListener("keydown", press);
      window.removeEventListener("keyup", release);
      window.removeEventListener("blur", letGo);
    };
  }, []);

  return (
    <div ref={box} className={styles.game} aria-hidden="true">
      <canvas ref={canvas} />
      <div ref={player} className={styles.player}>
        <Creature kind={kind} cutout />
      </div>
    </div>
  );
}

export function Score({ score, run }: { score: number; run: number }) {
  const { best } = useCollection();
  return (
    <div className={styles.score}>
      <strong>{score}</strong>
      <span>
        {run >= 5 ? `${run} in a row!` : best > 0 ? `Your best is ${best}` : "Catch them!"}
      </span>
    </div>
  );
}
