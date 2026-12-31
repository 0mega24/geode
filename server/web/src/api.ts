import { useQuery } from "@tanstack/react-query";

// The shapes of schema/batch.schema.json and of the queries in queries.sql.
export type Need = { item: string; name: string; wanted: number; have: number };
export type Goal = { name: string; item?: string; amount: number; have: number; needs: Need[] };
export type Goals = { profile: string; at: string; goals: Goal[] };
export type Stock = { profile: string; at: string; items: Record<string, number> };
export type Day = { day: string; profile: string; coins: number; kills: number };
export type Progress = { profile: string; name: string; low: number; high: number };
export type Pattern = {
  profile: string;
  what: string;
  name: string;
  area: string;
  sessions: number;
  median: number;
  low: number;
  high: number;
};
export type Suggestion = {
  id: number;
  profile: string;
  item: string;
  amount: number;
  reason: string;
  state: "open" | "accepted";
};

const KEY = "geode-token";
export const token = {
  get: () => localStorage.getItem(KEY) ?? "",
  set: (value: string) => localStorage.setItem(KEY, value),
  clear: () => localStorage.removeItem(KEY),
};

export class WrongToken extends Error {}

export async function call(path: string, method = "GET"): Promise<Response> {
  const answer = await fetch(`/v1/${path}`, { method, headers: { Authorization: `Bearer ${token.get()}` } });
  if (answer.status === 401) throw new WrongToken("The server does not know this token");
  if (!answer.ok) throw new Error(`The server answered ${answer.status}`);
  return answer;
}

export const useList = <T,>(path: string) =>
  useQuery({ queryKey: [path], queryFn: async () => (await (await call(path)).json()) as T[] });

const short = new Intl.NumberFormat("en", { notation: "compact", maximumFractionDigits: 1 });
export const number = (value: number) => short.format(value);
