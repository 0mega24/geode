import { useMutation, useQueryClient } from "@tanstack/react-query";
import { type ReactNode, useState } from "react";

import {
  call,
  type Day,
  type Goal,
  type Goals,
  number,
  type Pattern,
  type Progress,
  type Stock,
  type Suggestion,
  useList,
} from "./api.ts";

function State({ query, empty, children }: {
  query: { isPending: boolean; error: Error | null; data?: unknown[] | undefined };
  empty: string;
  children: ReactNode;
}) {
  if (query.isPending) return <p className="quiet">Loading</p>;
  if (query.error) return <p className="red" role="alert">{query.error.message}</p>;
  return query.data?.length ? children : <p className="quiet">{empty}</p>;
}

const missing = (goal: Goal) => goal.needs.filter((need) => need.wanted > need.have);

/** Items that more than one goal takes, when there is not enough for all of them. */
function conflicts(goals: Goal[]) {
  const all = new Map<string, { name: string; wanted: number; have: number; goals: string[] }>();
  for (const goal of goals) {
    for (const need of goal.needs) {
      const sum = all.get(need.item) ?? { name: need.name, wanted: 0, have: need.have, goals: [] };
      sum.wanted += need.wanted;
      sum.goals.push(goal.name);
      all.set(need.item, sum);
    }
  }
  return [...all.values()].filter((sum) => sum.goals.length > 1 && sum.wanted > sum.have);
}

export function GoalsTab() {
  const query = useList<Goals>("goals");
  return (
    <>
      <Suggestions />
      <State query={query} empty="No goals yet. Add one in the game with /geode goals add">
        {query.data?.map(({ profile, goals }) => {
          const shared = conflicts(goals);
          return (
            <section key={profile} aria-label={profile}>
              <h2>{profile}</h2>
              {shared.length > 0 && (
                <div className="card">
                  <h2>Wanted by more than one goal</h2>
                  {shared.map((sum) => (
                    <div className="row" key={sum.name}>
                      <span>{sum.name} <span className="quiet">{sum.goals.join(", ")}</span></span>
                      <span className="red">{number(sum.have)} of {number(sum.wanted)}</span>
                    </div>
                  ))}
                </div>
              )}
              <div className="cards">
                {goals.map((goal) => (
                  <article className="card" key={goal.name}>
                    <div className="row">
                      <b>{goal.name}</b>
                      {goal.amount > 0 && <span>{number(goal.have)} of {number(goal.amount)}</span>}
                    </div>
                    {goal.amount > 0 && <progress aria-label={goal.name} max={goal.amount} value={goal.have} />}
                    {missing(goal).map((need) => (
                      <div className="row quiet" key={need.item}>
                        <span>{need.name}</span>
                        <span className="red">{number(need.wanted - need.have)} missing</span>
                      </div>
                    ))}
                  </article>
                ))}
              </div>
            </section>
          );
        })}
      </State>
    </>
  );
}

function Suggestions() {
  const query = useList<Suggestion>("suggestions");
  const client = useQueryClient();
  const answer = useMutation({
    mutationFn: ({ id, word }: { id: number; word: "accept" | "refuse" }) => call(`suggestions/${id}/${word}`, "POST"),
    onSettled: () => client.invalidateQueries({ queryKey: ["suggestions"] }),
  });
  if (!query.data?.length) return null;
  return (
    <section className="card" aria-label="Suggestions">
      <h2>Suggestions</h2>
      {answer.error ? <p className="red" role="alert">{answer.error.message}</p> : null}
      {query.data.map((one) => (
        <div className="row" key={one.id}>
          <span>{number(one.amount)} {one.item} <span className="quiet">{one.reason}</span></span>
          {one.state === "accepted" ? (
            <span className="green">goes to the game</span>
          ) : (
            <span>
              <button type="button" disabled={answer.isPending} onClick={() => answer.mutate({ id: one.id, word: "accept" })}>
                Accept
              </button>{" "}
              <button type="button" disabled={answer.isPending} onClick={() => answer.mutate({ id: one.id, word: "refuse" })}>
                No
              </button>
            </span>
          )}
        </div>
      ))}
    </section>
  );
}

const SHOWN = 200;

export function StockTab() {
  const query = useList<Stock>("stock");
  const [part, setPart] = useState("");
  const wanted = part.trim().toUpperCase().replaceAll(" ", "_");
  return (
    <State query={query} empty="No stock yet. It comes when you play with the link on">
      <input aria-label="Search the stock" placeholder="Search" value={part} onChange={(e) => setPart(e.target.value)} />
      {query.data?.map(({ profile, items }) => {
        const found = Object.entries(items).filter(([id]) => id.includes(wanted)).sort((a, b) => b[1] - a[1]);
        return (
          <section className="card" key={profile} aria-label={profile}>
            <h2>{profile} <span className="quiet">{found.length} kinds</span></h2>
            {found.slice(0, SHOWN).map(([id, count]) => (
              <div className="row" key={id}><span>{id}</span><span>{number(count)}</span></div>
            ))}
            {found.length > SHOWN && <p className="quiet">The first {SHOWN}. Search for the others.</p>}
          </section>
        );
      })}
    </State>
  );
}

export function ProgressTab() {
  const days = useList<Day>("days");
  const progress = useList<Progress>("progress");
  const grown = progress.data?.filter((one) => one.high > one.low) ?? [];
  return (
    <>
      <section className="card">
        <h2>The last 30 days</h2>
        <State query={days} empty="Nothing counted yet">
          <table>
            <thead><tr><th>Day</th><th>Profile</th><th className="end">Coins</th><th className="end">Kills</th></tr></thead>
            <tbody>
              {days.data?.map((day) => (
                <tr key={day.day + day.profile}>
                  <td>{new Date(day.day).toLocaleDateString()}</td>
                  <td>{day.profile}</td>
                  <td className="end coins">{number(day.coins)}</td>
                  <td className="end">{number(day.kills)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </State>
      </section>
      <section className="card">
        <h2>What went up in that time</h2>
        <State query={{ ...progress, data: grown }} empty="No two pulls of the profile yet">
          {grown.map((one) => (
            <div className="row" key={one.profile + one.name}>
              <span>{one.name} <span className="quiet">{one.profile}</span></span>
              <span><span className="green">+{number(one.high - one.low)}</span> to {number(one.high)}</span>
            </div>
          ))}
        </State>
      </section>
    </>
  );
}

/** Below this a rate is chance. */
const ENOUGH = 5;

export function PatternsTab() {
  const query = useList<Pattern>("patterns");
  return (
    <State query={query} empty="Nothing yet. A place counts after 5 minutes in one session">
      <section className="card">
        <h2>Your own rates by place, last 90 days</h2>
        <table>
          <thead>
            <tr>
              <th>What</th><th>Place</th><th className="end">An hour</th><th className="end">Lowest to highest</th>
              <th className="end">Sessions</th>
            </tr>
          </thead>
          <tbody>
            {query.data?.map((one) => (
              <tr key={[one.profile, one.what, one.name, one.area].join()}>
                <td>{one.name}</td>
                <td>{one.area}</td>
                {one.sessions < ENOUGH ? (
                  <td className="end quiet" colSpan={2}>not enough yet</td>
                ) : (
                  <>
                    <td className="end">{number(one.median)}</td>
                    <td className="end quiet">{number(one.low)} to {number(one.high)}</td>
                  </>
                )}
                <td className="end">{one.sessions}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </section>
    </State>
  );
}
