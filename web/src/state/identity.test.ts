import { expect, test } from "vitest";
import { DRAWN } from "../art/creatures";
import { AVATARS, randomIdentity } from "./identity";

test("every avatar in the shared list has a drawing", () => {
  expect([...DRAWN].sort()).toEqual([...AVATARS].sort());
});

test("a name with a drawn creature gets that drawing", () => {
  for (let i = 0; i < 500; i++) {
    const { name, avatar } = randomIdentity();
    expect(name).toMatch(/^[A-Z][a-z]+ [A-Z][a-z]+$/);
    const creature = name.split(" ")[1]?.toLowerCase() ?? "";
    if (AVATARS.includes(creature)) expect(avatar).toBe(creature);
  }
});
