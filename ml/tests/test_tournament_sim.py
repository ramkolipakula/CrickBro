import pytest
from fastapi.testclient import TestClient

from crickbro_ml.app import app
from crickbro_ml.tournament_sim import (
    CompletedMatchNRRInput,
    CompetitionRules,
    PlayerProjectionInput,
    RemainingFixture,
    TeamStanding,
    compute_completed_match_nrr_contribution,
    cricket_overs_to_balls,
    simulate_tournament,
)


def test_cricket_over_notation_legal_balls_not_decimal():
    assert cricket_overs_to_balls(19.4) == 118
    assert cricket_overs_to_balls(20.0) == 120
    with pytest.raises(ValueError):
        cricket_overs_to_balls(19.6)
    with pytest.raises(ValueError):
        cricket_overs_to_balls(19.25)
    with pytest.raises(ValueError):
        cricket_overs_to_balls(-1.0)
    with pytest.raises(ValueError):
        TeamStanding(team="Bad", overs_faced=-0.1)


def test_completed_match_nrr_all_out_reduced_overs_dls_and_abandoned():
    # All-out in 17.2 overs uses full 20.0 allotted overs (120 balls), not 104 balls
    all_out = compute_completed_match_nrr_contribution(
        CompletedMatchNRRInput(
            runs_team_1=140,
            overs_faced_team_1=17.2,
            all_out_team_1=True,
            runs_team_2=141,
            overs_faced_team_2=18.3,
            all_out_team_2=False,
            allotted_overs=20.0,
        )
    )
    assert all_out["status"] == "OK"
    assert all_out["t1_balls_faced"] == 120
    assert all_out["t2_balls_faced"] == 111  # 18*6 + 3

    # Reduced-overs non-DLS match: all-out uses reduced_overs (72 balls), NOT full allotted_overs (120 balls)
    reduced = compute_completed_match_nrr_contribution(
        CompletedMatchNRRInput(
            runs_team_1=95,
            overs_faced_team_1=10.4,
            all_out_team_1=True,
            runs_team_2=96,
            overs_faced_team_2=11.1,
            all_out_team_2=False,
            allotted_overs=20.0,
            reduced_overs_team_1=12.0,
            reduced_overs_team_2=12.0,
        )
    )
    assert reduced["status"] == "OK"
    assert reduced["t1_balls_faced"] == 72
    assert reduced["t2_balls_faced"] == 67

    # DLS-adjusted completed chase with valid target/overs uses revised_target - 1 over revised_overs
    dls_ok = compute_completed_match_nrr_contribution(
        CompletedMatchNRRInput(
            runs_team_1=180,
            overs_faced_team_1=20.0,
            all_out_team_1=False,
            runs_team_2=125,
            overs_faced_team_2=10.4,
            all_out_team_2=False,
            allotted_overs=20.0,
            is_dls=True,
            dls_revised_target=120,
            dls_revised_overs=12.0,
        )
    )
    assert dls_ok["status"] == "OK"
    assert dls_ok["t1_runs_for"] == 119
    assert dls_ok["t1_balls_faced"] == 72
    assert dls_ok["t2_balls_faced"] == 64

    # DLS-adjusted match missing revised target/overs fails closed
    dls_missing = compute_completed_match_nrr_contribution(
        CompletedMatchNRRInput(
            runs_team_1=180,
            overs_faced_team_1=20.0,
            all_out_team_1=False,
            runs_team_2=125,
            overs_faced_team_2=12.0,
            all_out_team_2=False,
            allotted_overs=20.0,
            is_dls=True,
        )
    )
    assert dls_missing["status"] == "INSUFFICIENT_DATA"

    # Unsupported DLS par-score early curtailment (below target, not all out, fewer overs than revised) fails closed
    dls_par_curtailed = compute_completed_match_nrr_contribution(
        CompletedMatchNRRInput(
            runs_team_1=180,
            overs_faced_team_1=20.0,
            all_out_team_1=False,
            runs_team_2=90,
            overs_faced_team_2=9.3,
            all_out_team_2=False,
            allotted_overs=20.0,
            is_dls=True,
            dls_revised_target=120,
            dls_revised_overs=12.0,
        )
    )
    assert dls_par_curtailed["status"] == "INSUFFICIENT_DATA"

    # Abandoned / no-result excluded from NRR denominators
    abandoned = compute_completed_match_nrr_contribution(
        CompletedMatchNRRInput(
            runs_team_1=50,
            overs_faced_team_1=6.0,
            all_out_team_1=False,
            runs_team_2=0,
            overs_faced_team_2=0.0,
            all_out_team_2=False,
            allotted_overs=20.0,
            abandoned_or_no_result=True,
        )
    )
    assert abandoned["t1_balls_faced"] == 0
    assert abandoned["t2_balls_faced"] == 0


def test_tournament_sim_reproducibility_ties_dls_rejection_and_fail_closed():
    assert simulate_tournament([], [], None)["status"] == "INSUFFICIENT_DATA"

    standings = [
        TeamStanding(team="A", points=10, wins=5, runs_for=900, overs_faced=100.0, runs_against=850, overs_bowled=100.0),
        TeamStanding(team="B", points=8, wins=4, runs_for=880, overs_faced=100.0, runs_against=890, overs_bowled=100.0),
        TeamStanding(team="C", points=6, wins=3, runs_for=820, overs_faced=100.0, runs_against=870, overs_bowled=100.0),
    ]
    # DLS-flagged future fixture must fail closed
    dls_future = simulate_tournament(
        standings,
        [RemainingFixture(match_id="f1", team_a="A", team_b="B", p_team_a_win=0.5, is_dls=True)],
        CompetitionRules(),
    )
    assert dls_future["status"] == "INSUFFICIENT_DATA"

    fixtures = [
        RemainingFixture(match_id="f1", team_a="A", team_b="B", p_team_a_win=0.55, p_tie=0.05, overs_limit=15.0),
        RemainingFixture(match_id="f2", team_a="B", team_b="C", p_team_a_win=0.55),
    ]
    rules = CompetitionRules(qualification_slots=2, allotted_overs=20.0, p_abandoned=0.1, super_over_tie_break=True)
    players = [
        PlayerProjectionInput(player_id="p_ok", team="A", status="OK", expected_per_match=35.0, interval_low=20.0, interval_high=50.0, remaining_matches=2),
        PlayerProjectionInput(player_id="p_low", team="B", status="INSUFFICIENT_DATA"),
    ]

    r1 = simulate_tournament(standings, fixtures, rules, players, n_simulations=500, seed=99)
    r2 = simulate_tournament(standings, fixtures, rules, players, n_simulations=500, seed=99)
    assert r1 == r2
    assert r1["status"] == "OK"
    assert r1["leader_projections"][0]["is_guaranteed_ranking"] is False
    assert r1["leader_projections"][1]["status"] == "INSUFFICIENT_DATA"

    # Tied match without Super Over splits points_tie equally; abandoned splits points_no_result
    tie_split = simulate_tournament(
        [TeamStanding(team="A"), TeamStanding(team="B")],
        [RemainingFixture(match_id="t1", team_a="A", team_b="B", p_team_a_win=0.0, p_tie=1.0)],
        CompetitionRules(points_win=2, points_tie=1, qualification_slots=1, super_over_tie_break=False),
        n_simulations=10,
        seed=7,
    )
    assert tie_split["status"] == "OK"


def _valid_tournament_payload(seed: int = 42, n_simulations: int = 200) -> dict:
    return {
        "competition_id": "ipl-2026",
        "rules": {"qualification_slots": 1, "allotted_overs": 20.0},
        "standings": [{"team": "A", "points": 4}, {"team": "B", "points": 2}],
        "fixtures": [{"match_id": "m1", "team_a": "A", "team_b": "B", "p_team_a_win": 0.7}],
        "n_simulations": n_simulations,
        "seed": seed,
    }


def test_tournament_api_feature_flag_missing_returns_unavailable(monkeypatch):
    monkeypatch.delenv("CRICKBRO_TOURNAMENT_SIM_ENABLED", raising=False)
    monkeypatch.delenv("CRICKBRO_TOURNAMENT_SIM_AUTH_TOKEN", raising=False)
    client = TestClient(app)

    resp = client.post("/predict/tournament-intelligence", json=_valid_tournament_payload())
    assert resp.status_code == 200
    body = resp.json()
    assert body["status"] == "UNAVAILABLE"
    assert body["teams"] == []
    assert client.get("/health").json()["tournament_sim_enabled"] is False


def test_tournament_api_feature_flag_false_returns_unavailable(monkeypatch):
    monkeypatch.setenv("CRICKBRO_TOURNAMENT_SIM_ENABLED", "false")
    monkeypatch.setenv("CRICKBRO_TOURNAMENT_SIM_AUTH_TOKEN", "secret-token-12345")
    client = TestClient(app)

    resp = client.post(
        "/predict/tournament-intelligence",
        json=_valid_tournament_payload(),
        headers={"Authorization": "Bearer secret-token-12345"},
    )
    assert resp.status_code == 200
    body = resp.json()
    assert body["status"] == "UNAVAILABLE"
    assert body["teams"] == []


def test_tournament_api_feature_flag_true_without_valid_authorization_rejected(monkeypatch):
    monkeypatch.setenv("CRICKBRO_TOURNAMENT_SIM_ENABLED", "true")
    client = TestClient(app)

    # 1. Flag true but server auth token not configured -> fail closed (403 UNAVAILABLE)
    monkeypatch.delenv("CRICKBRO_TOURNAMENT_SIM_AUTH_TOKEN", raising=False)
    resp_unconfigured = client.post(
        "/predict/tournament-intelligence",
        json=_valid_tournament_payload(),
        headers={"Authorization": "Bearer anything"},
    )
    assert resp_unconfigured.status_code == 403
    assert resp_unconfigured.json()["status"] == "UNAVAILABLE"
    assert resp_unconfigured.json()["teams"] == []

    # 2. Server auth token configured, caller omits Authorization header -> 401 UNAVAILABLE
    monkeypatch.setenv("CRICKBRO_TOURNAMENT_SIM_AUTH_TOKEN", "secret-token-12345")
    resp_no_header = client.post("/predict/tournament-intelligence", json=_valid_tournament_payload())
    assert resp_no_header.status_code == 401
    assert resp_no_header.json()["status"] == "UNAVAILABLE"
    assert resp_no_header.json()["teams"] == []

    # 3. Wrong Bearer token -> 403 UNAVAILABLE
    resp_wrong_token = client.post(
        "/predict/tournament-intelligence",
        json=_valid_tournament_payload(),
        headers={"Authorization": "Bearer wrong-token"},
    )
    assert resp_wrong_token.status_code == 403
    assert resp_wrong_token.json()["status"] == "UNAVAILABLE"
    assert resp_wrong_token.json()["teams"] == []


def test_tournament_api_feature_flag_true_with_valid_auth_and_missing_rules_fixtures(monkeypatch):
    monkeypatch.setenv("CRICKBRO_TOURNAMENT_SIM_ENABLED", "true")
    monkeypatch.setenv("CRICKBRO_TOURNAMENT_SIM_AUTH_TOKEN", "secret-token-12345")
    headers = {"Authorization": "Bearer secret-token-12345"}
    client = TestClient(app)

    # Missing competition rules and fixtures -> INSUFFICIENT_DATA
    resp_missing = client.post(
        "/predict/tournament-intelligence",
        json={"competition_id": "ipl-2026", "standings": [], "fixtures": []},
        headers=headers,
    )
    assert resp_missing.status_code == 200
    assert resp_missing.json()["status"] == "INSUFFICIENT_DATA"

    # Invalid over notation (19.6) fails closed
    bad_overs = client.post(
        "/predict/tournament-intelligence",
        json={
            "competition_id": "ipl-2026",
            "rules": {"qualification_slots": 1, "allotted_overs": 20.0},
            "standings": [{"team": "A", "overs_faced": 19.6}, {"team": "B"}],
            "fixtures": [{"match_id": "m1", "team_a": "A", "team_b": "B", "p_team_a_win": 0.7}],
        },
        headers=headers,
    )
    assert bad_overs.status_code == 200
    assert bad_overs.json()["status"] == "INSUFFICIENT_DATA"

    # Authorized & valid -> OK and seeded reproducible
    resp_ok_1 = client.post(
        "/predict/tournament-intelligence",
        json=_valid_tournament_payload(seed=42, n_simulations=200),
        headers=headers,
    )
    resp_ok_2 = client.post(
        "/predict/tournament-intelligence",
        json=_valid_tournament_payload(seed=42, n_simulations=200),
        headers=headers,
    )
    assert resp_ok_1.status_code == 200
    assert resp_ok_1.json()["status"] == "OK"
    assert len(resp_ok_1.json()["teams"]) == 2
    assert resp_ok_1.json() == resp_ok_2.json()
