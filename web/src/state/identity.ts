import lists from "../../../contract/identities.json";

export type Identity = { name: string; avatar: string };

export const AVATARS = lists.avatars;

const pick = (from: string[]) => from[Math.floor(Math.random() * from.length)] as string;

export const randomName = () => `${pick(lists.adjectives)} ${pick(lists.creatures)}`;

/** A name that contains a drawn creature gets that drawing. */
export function randomIdentity(): Identity {
  const name = randomName();
  const creature = name.split(" ")[1]?.toLowerCase() ?? "";
  return { name, avatar: AVATARS.includes(creature) ? creature : pick(AVATARS) };
}
