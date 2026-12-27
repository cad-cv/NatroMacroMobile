# State (rewrite at the end of every session)

**Milestone:** first unattended loop on the F4 with real Roblox: join, claim hive, cannon + glider to the field, sprinkler,
gather, walk home, make honey (`bss.sh macro <id> on`, or "Start macro" on the dashboard).

**Works on the F4:** all of the above on clone 2 (move speed 26, hive 3, Pine Tree). Natro's files run unmodified.
Both clones: lowest graphics (manual, 1 of 10) and touch camera mode Classic, saved by leaving the game normally.

**Not done yet:** haste/buffs are not read, so walks overshoot while haste is active; balloon conversion; field drift
compensation; sprinkler types other than Supreme/Basic; dispensers, boosters, planters; settings on the dashboard;
a simulator test of the whole loop; long runs with both clones.

**Watch out:** Roblox sometimes ignores the join link and
stays on its home screen (seen on clone 1); the macro retries.

**Last tests:** Level 1 (`:ahk`, `:engine`, `:daemon` unit tests) green. Level 2 and 3 have to be rerun for the new daemon.

**Next step:** let clone 1 run the loop too, then read the buff icons (haste) and pass them to `ScriptHost`.
