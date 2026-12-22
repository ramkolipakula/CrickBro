from datetime import date, timedelta

from crickbro_ml.player_features import (
    PlayerAppearance,
    build_player_samples,
    check_eligibility,
)


def test_independent_task_eligibility_and_cross_task_isolation():
    assert check_eligibility("BATTING", 10, 60)[0] == "OK"
    assert check_eligibility("BATTING", 9, 100)[0] == "INSUFFICIENT_DATA"
    assert check_eligibility("BATTING", 12, 59)[0] == "INSUFFICIENT_DATA"
    assert check_eligibility("BOWLING", 10, 60)[0] == "OK"
    assert check_eligibility("BOWLING", 9, 120)[0] == "INSUFFICIENT_DATA"
    assert check_eligibility("BOWLING", 15, 59)[0] == "INSUFFICIENT_DATA"


def test_format_separation_t20_odi_test_and_bowling_exclusion():
    start = date(2025, 1, 1)
    apps = []
    # Mix T20, ODI, TEST and did-not-bowl records
    for i in range(12):
        apps.append(
            PlayerAppearance(
                player_id="p1",
                match_id=f"t20_{i}",
                match_date=start + timedelta(days=i),
                format="T20",
                batted=True,
                runs_scored=25,
                balls_faced=18,
                bowled=False,
                legal_balls_bowled=0,
            )
        )
        apps.append(
            PlayerAppearance(
                player_id="p1",
                match_id=f"odi_{i}",
                match_date=start + timedelta(days=30 + i),
                format="ODI",
                batted=True,
                runs_scored=55,
                balls_faced=60,
                bowled=True,
                wickets_taken=2,
                runs_conceded=40,
                legal_balls_bowled=48,
            )
        )
        apps.append(
            PlayerAppearance(
                player_id="p1",
                match_id=f"test_{i}",
                match_date=start + timedelta(days=60 + i),
                format="TEST",
                batted=True,
                runs_scored=70,
                balls_faced=120,
                bowled=True,
                wickets_taken=3,
                runs_conceded=60,
                legal_balls_bowled=90,
            )
        )

    t20_bat = build_player_samples(apps, "T20", "BATTING", "NEXT_1_MATCH", start + timedelta(days=6), start + timedelta(days=9))
    t20_bowl = build_player_samples(apps, "T20", "BOWLING", "NEXT_1_MATCH", start + timedelta(days=6), start + timedelta(days=9))
    odi_bowl = build_player_samples(apps, "ODI", "BOWLING", "NEXT_1_MATCH", start + timedelta(days=36), start + timedelta(days=39))
    test_bat = build_player_samples(apps, "TEST", "BATTING", "NEXT_1_MATCH", start + timedelta(days=66), start + timedelta(days=69))

    assert all(s.format == "T20" and s.target == 25.0 for s in t20_bat)
    assert len(t20_bowl) == 0  # Batting eligibility never qualifies bowling
    assert len(odi_bowl) > 0 and all(s.format == "ODI" and s.target == 2.0 for s in odi_bowl)
    assert len(test_bat) > 0 and all(s.format == "TEST" and s.target == 70.0 for s in test_bat)


def test_dnb_abandoned_not_out_and_zero_future_leakage():
    start = date(2025, 1, 1)
    apps = []
    for i in range(15):
        d = start + timedelta(days=i * 3)
        apps.append(
            PlayerAppearance(
                player_id="p1",
                match_id=f"m{i}",
                match_date=d,
                format="T20",
                batted=(i != 5),  # i=5 is DNB
                runs_scored=30 + i * 2 if i != 5 else 0,
                balls_faced=20 if i != 5 else 0,
                not_out=(i % 2 == 0),
                abandoned=(i == 8),  # i=8 is abandoned
            )
        )

    samples = build_player_samples(
        apps,
        fmt="T20",
        task="BATTING",
        horizon="NEXT_1_MATCH",
        t_train_end=start + timedelta(days=25),
        t_val_end=start + timedelta(days=35),
    )
    origin_ids = {s.match_id for s in samples}
    assert "m5" not in origin_ids
    assert "m8" not in origin_ids
    for s in samples:
        assert all(td > s.match_date for td in s.target_match_dates)
        assert s.features["prior_innings"] >= 1.0


def test_rolling_5_match_complete_window_and_chronological_purge():
    start = date(2025, 1, 1)
    apps = [
        PlayerAppearance(
            player_id="p1",
            match_id=f"m{i}",
            match_date=start + timedelta(days=i * 2),
            format="ODI",
            batted=True,
            runs_scored=40 + i,
            balls_faced=35,
        )
        for i in range(25)
    ]
    t_train_end = start + timedelta(days=20)
    t_val_end = start + timedelta(days=34)

    samples = build_player_samples(
        apps,
        fmt="ODI",
        task="BATTING",
        horizon="ROLLING_5_MATCH",
        t_train_end=t_train_end,
        t_val_end=t_val_end,
    )
    assert len(samples) > 0
    # Last 4 appearances in test cannot form a complete 5-appearance window
    assert all(len(s.target_match_dates) == 5 for s in samples)
    assert max(s.match_date for s in samples) <= start + timedelta(days=19 * 2)
    for s in samples:
        if s.split == "train":
            assert s.match_date < t_train_end
            assert all(td < t_train_end for td in s.target_match_dates)
        elif s.split == "validation":
            assert t_train_end <= s.match_date < t_val_end
            assert all(td < t_val_end for td in s.target_match_dates)
        else:
            assert s.match_date >= t_val_end
