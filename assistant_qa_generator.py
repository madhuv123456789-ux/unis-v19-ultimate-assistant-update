import json
from pathlib import Path

ROOT = Path(__file__).resolve().parent
OUT_DIR = ROOT / "conversation_qa_bank"
OUT_DIR.mkdir(exist_ok=True)

categories = {
    "general_greeting": {
        "base_questions": [
            "hello",
            "hi",
            "good morning",
            "good evening",
            "good afternoon",
            "hey there",
            "nice to meet you",
            "hello there",
            "hi there",
            "good night",
        ],
        "answers": [
            "Hello! I am UNIS, and I am happy to help you today.",
            "Hi! I am UNIS, your personal assistant. How can I help you today?",
            "Good to see you. I am UNIS, and I am ready to assist you.",
            "Hello there! I am UNIS. I can help with tasks, questions, calls, reminders, and app actions.",
        ],
    },
    "assistant_identity": {
        "base_questions": [
            "who are you",
            "what is your name",
            "what are you",
            "tell me about yourself",
            "who made you",
            "who developed you",
            "what is your purpose",
        ],
        "answers": [
            "I am UNIS, your personal voice assistant designed to help with daily tasks and device support.",
            "I am UNIS, a digital assistant created to help with questions, reminders, app controls, and friendly conversation.",
            "I am UNIS, and my goal is to make your digital life easier through voice assistance and practical support.",
        ],
    },
    "app_support": {
        "base_questions": [
            "how do i open the app",
            "how do i install the app",
            "how do i update the app",
            "how do i reset the app",
            "why is the app not opening",
            "how do i enable permissions",
            "how do i fix app errors",
            "how do i troubleshoot the app",
        ],
        "answers": [
            "Open the app from the launcher, confirm the required permissions are allowed, and restart the app if it does not respond.",
            "To install the app, enable installation from trusted sources and open the downloaded APK or file correctly.",
            "If the app is not opening, check permissions, storage, overlay access, and Android system restrictions before restarting it.",
        ],
    },
    "software_support": {
        "base_questions": [
            "what software do you support",
            "how do i fix a software issue",
            "can you help with bugs",
            "can you troubleshoot my app",
            "can you help with technical problems",
            "how do i check app logs",
        ],
        "answers": [
            "I can assist with app troubleshooting, feature checks, permission issues, voice setup, and common software support questions.",
            "For software issues, start by checking permissions, connectivity, app updates, and whether the feature is supported on your device.",
            "I can guide you through bug checks, configuration review, and basic troubleshooting steps for app-related issues.",
        ],
    },
    "customer_service": {
        "base_questions": [
            "can you help me",
            "i need support",
            "i need assistance",
            "i need help with my app",
            "can you guide me",
            "i need a professional answer",
        ],
        "answers": [
            "Of course. I can help with app support, configuration, troubleshooting, and general customer guidance in a professional and friendly manner.",
            "Certainly. I am here to assist you with practical, step-by-step guidance for your issue.",
            "Yes, I can help. Please tell me the exact problem and I will guide you toward the best next step.",
        ],
    },
    "daily_life": {
        "base_questions": [
            "set a reminder",
            "remind me later",
            "what is the time",
            "what is the date",
            "what is today",
            "what can you do for me",
            "help me organize my day",
        ],
        "answers": [
            "I can help you with reminders, time checks, scheduling, and routine daily support.",
            "I can help organize your day by managing reminders, checking time, and assisting with quick tasks.",
            "Absolutely. I can keep your daily flow organized with reminders, schedules, and simple assistance.",
        ],
    },
    "professional": {
        "base_questions": [
            "can you help with business tasks",
            "can you help with office work",
            "can you help with professional communication",
            "can you help with work efficiency",
            "can you draft a professional reply",
        ],
        "answers": [
            "Yes. I can help with professional communication, task planning, summaries, and business-oriented assistance.",
            "I can support professional workflows by helping with scheduling, summaries, documentation, and communication drafts.",
            "I can assist with structured, professional responses and workplace support in a clear and efficient way.",
        ],
    },
    "education": {
        "base_questions": [
            "can you explain this",
            "help me study",
            "teach me a concept",
            "can you simplify this topic",
            "i need learning support",
        ],
        "answers": [
            "Yes. I can explain concepts clearly, summarize information, and help you learn step by step.",
            "I can break complex ideas into simple explanations and guide you through study support.",
            "Of course. I can support learning with clear explanations, examples, and simplified guidance.",
        ],
    },
    "finance": {
        "base_questions": [
            "how do i track expenses",
            "how can i manage budget",
            "how do i save money",
            "how do i create a budget plan",
            "can you help with finances",
        ],
        "answers": [
            "I can help you organize expenses, track spending, and build a practical budget plan.",
            "A good budget starts with tracking essentials, reducing waste, and setting a weekly savings target.",
            "I can help with simple financial planning, budgeting guidance, and efficient cost tracking.",
        ],
    },
    "security": {
        "base_questions": [
            "how do i protect my account",
            "how do i secure my device",
            "how do i enable security features",
            "i need privacy help",
            "how do i protect my app data",
        ],
        "answers": [
            "Use strong passwords, enable two-factor authentication, and review application permissions regularly for better security.",
            "I can guide you through secure app usage, permission checks, and device safety best practices.",
            "Privacy is important. I can help you protect your app access, device settings, and sensitive data.",
        ],
    },
    "travel": {
        "base_questions": [
            "how do i plan a trip",
            "can you help with travel booking",
            "what should i pack",
            "how do i prepare for travel",
        ],
        "answers": [
            "I can help you organize travel plans, check essentials, and prepare a simple trip checklist.",
            "A good trip plan includes route planning, bookings, essentials, and a clear backup checklist.",
            "I can assist you with travel preparation, packing support, and a structured plan for your trip.",
        ],
    },
    "health": {
        "base_questions": [
            "how can i stay healthy",
            "how do i build a healthy routine",
            "can you help with wellness",
            "what are good health habits",
        ],
        "answers": [
            "Healthy routines are built around sleep, hydration, regular activity, and managing stress effectively.",
            "I can help you create a simple wellness plan and maintain healthy daily habits.",
            "Good health starts with consistent routines, balanced habits, and realistic daily steps.",
        ],
    },
    "general_knowledge": {
        "base_questions": [
            "what is artificial intelligence",
            "what is machine learning",
            "what is cloud computing",
            "what is software engineering",
            "what is a digital assistant",
        ],
        "answers": [
            "Artificial intelligence refers to systems that can understand patterns, make decisions, and help automate tasks using data and logic.",
            "Machine learning is a field of AI where systems learn patterns from data and improve without being explicitly programmed for every case.",
            "Cloud computing means delivering computing resources such as storage and processing over the internet instead of local hardware only.",
        ],
    },
}

# Expand into a large but manageable question bank using structured patterns.
# This produces a large dataset without needing a hard-coded 100k list.

def generate_bank(target_count=100_000):
    records = []
    name_list = [
        "sir", "madam", "friend", "customer", "user", "team", "brother",
        "sister", "client", "visitor", "member", "colleague", "manager",
        "student", "developer", "admin", "business owner", "partner"
    ]
    intent_words = [
        "please", "kindly", "quickly", "professionally", "clearly", "efficiently",
        "smoothly", "friendly", "step by step", "easily", "confidently"
    ]

    index = 0
    for category_name, category in categories.items():
        for q in category["base_questions"]:
            for answer in category["answers"]:
                for name in name_list:
                    question = f"{q} {name}"
                    records.append({
                        "id": index,
                        "category": category_name,
                        "question": question,
                        "answer": answer,
                    })
                    index += 1
                    if index >= target_count:
                        return records

            for word in intent_words:
                question = f"{q} {word}"
                records.append({
                    "id": index,
                    "category": category_name,
                    "question": question,
                    "answer": category["answers"][0],
                })
                index += 1
                if index >= target_count:
                    return records

    # Fill remaining count with generic variations for a large bank.
    while index < target_count:
        for category_name, category in categories.items():
            for q in category["base_questions"][:5]:
                question = f"{q} {index}"
                answer = category["answers"][index % len(category["answers"])]
                records.append({
                    "id": index,
                    "category": category_name,
                    "question": question,
                    "answer": answer,
                })
                index += 1
                if index >= target_count:
                    return records
    return records

records = generate_bank(100_000)
file_path = OUT_DIR / "assistant_question_bank.json"
with file_path.open("w", encoding="utf-8") as fh:
    json.dump({"count": len(records), "questions": records}, fh, ensure_ascii=False, indent=2)

print(f"Generated {len(records)} question/answer pairs at {file_path}")
