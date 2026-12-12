"""Generate FSRS reference vectors from py-fsrs (MIT) for the Kotlin port's tests.

Usage: pip install fsrs==6.3.4 && python tools/gen_fsrs_reference.py > core/src/test/resources/fsrs-reference.json
"""
import json
from datetime import datetime, timedelta, timezone

from fsrs import Card, Rating, Scheduler

SEQUENCES = [
    [3, 3, 3, 3, 3, 3],
    [1, 3, 3, 1, 3, 4],
    [4, 4, 2, 3, 1, 1, 3, 3],
    [2, 2, 3, 2, 3, 3],
    [1, 1, 1, 3, 3, 3, 3],
    [3, 3, 3, 1, 1, 3, 3, 4],
]
# Review late (x1.5 of the interval) in one variant to exercise retrievability < desired.
LATENESS = [1.0, 1.5]

scheduler = Scheduler(enable_fuzzing=False)
start = datetime(2026, 1, 1, 0, 0, tzinfo=timezone.utc)
out = []
for lateness in LATENESS:
    for seq in SEQUENCES:
        card = Card(card_id=1, due=start)
        now = start
        steps = []
        for r in seq:
            card, _ = scheduler.review_card(card, Rating(r), now)
            steps.append({
                "rating": r,
                "reviewedAt": int(now.timestamp() * 1000),
                "state": card.state.value,
                "step": card.step,
                "stability": card.stability,
                "difficulty": card.difficulty,
                "due": int(card.due.timestamp() * 1000),
            })
            now = now + (card.due - now) * lateness
        out.append({"lateness": lateness, "steps": steps})
print(json.dumps(out, indent=1))
