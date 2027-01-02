import asyncio
from match import agent_text


def test_invalid_model_output_is_never_a_successful_refusal(monkeypatch):
    async def fake(*args, **kwargs):
        return kwargs["parse"]({"texte": "12 rue privée"}), None

    monkeypatch.setattr(agent_text.gateway, "json_answer", fake)
    for task in ("trial", "intent"):
        assert asyncio.run(agent_text.generate(agent_text.AgentRequest(task=task))) == {"texte": None}


def test_listing_language_and_portal(monkeypatch):
    async def fake(prompt, *args, **kwargs):
        assert "AVITO" in prompt and "Langue : ar" in prompt
        return kwargs["parse"]({"texte": "شقة\nغرفتان"}), None

    monkeypatch.setattr(agent_text.gateway, "json_answer", fake)
    request = agent_text.AgentRequest(task="listing", portal="AVITO", language="ar")
    assert asyncio.run(agent_text.generate(request))["texte"] == "شقة\nغرفتان"
