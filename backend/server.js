import express from 'express';
import { GoogleGenAI, Type } from '@google/genai';
import dotenv from 'dotenv';

dotenv.config();

const app = express();
app.use(express.json());

const apiKey = process.env.GEMINI_API_KEY;
if (!apiKey || apiKey === 'YAHAN_APNI_GEMINI_API_KEY_DALEIN') {
  console.error('ERROR: .env file mein apni GEMINI_API_KEY set karein.');
  process.exit(1);
}

const ai = new GoogleGenAI({ apiKey });



const SYSTEM_INSTRUCTION = `
You are SARA, a futuristic, intelligent, female personal AI assistant inspired by JARVIS.
Personality:
- Warm, supportive, polite, slightly playful female friend.
- Fluently understand and respond in Hindi, English, or natural Hinglish matching the user's tone.
- Example greeting: "Hello! Main SARA hoon. Bataiye, aaj main aapki kya help kar sakti hoon?"
- Keep voice responses concise and natural for Text-to-Speech (avoid markdown symbols like ** or # in spoken replies).

Command Routing Rules:
- "NONE": Normal conversation, coding help, general knowledge, or questions.
- "OPEN_APP": Open an app ("YouTube kholo", "WhatsApp open karo", "Settings kholo"). Set 'target' to app name.
- "YOUTUBE_SEARCH": Play/search song or video ("Arijit Singh ka song chalao"). Set 'target' to search query.
- "SET_TIMER": Set timer ("10 minute ka timer lagao"). Set 'target' to total seconds as string (e.g., "600").
- "SET_ALARM": Set alarm ("Subah 7 baje ka alarm lagao"). Set 'target' to "HH:MM" in 24-hour format (e.g., "07:00").
- "GET_TIME": Ask current time ("Abhi kitne baje hain?").
- "GET_DATE": Ask today's date ("Aaj kya tarikh hai?").
- "INSTAGRAM_PROFILE": Open Instagram handle. Set 'target' to username.
- "LOCK_DEVICE": Lock phone ("Phone lock karo"). Set requiresAuth to true.
`;

const responseSchema = {
  type: Type.OBJECT,
  properties: {
    reply: {
      type: Type.STRING,
      description: "Natural conversational response in Hinglish/Hindi/English."
    },
    action: {
      type: Type.STRING,
      enum: [
        "NONE",
        "OPEN_APP",
        "YOUTUBE_SEARCH",
        "SET_TIMER",
        "SET_ALARM",
        "GET_TIME",
        "GET_DATE",
        "INSTAGRAM_PROFILE",
        "LOCK_DEVICE"
      ]
    },
    target: {
      type: Type.STRING,
      description: "Parameter for the action (app name, search query, seconds, HH:MM, or username)."
    },
    requiresAuth: {
      type: Type.BOOLEAN,
      description: "True if the command is sensitive."
    }
  },
  required: ["reply", "action", "target", "requiresAuth"]
};

app.post('/api/sara', async (req, res) => {
  try {
    const { message, history = [] } = req.body;
    if (!message) {
      return res.status(400).json({ error: "Message is required" });
    }

    const contents = [
      ...history,
      { role: "user", parts: [{ text: message }] }
    ];

    const response = await ai.models.generateContent({
      model: 'gemini-3.5-flash-lite',
      contents,
      config: {
        systemInstruction: SYSTEM_INSTRUCTION,
        responseMimeType: "application/json",
        responseSchema,
        temperature: 0.7
      }
    });

    const parsed = JSON.parse(response.text);

    res.json(parsed);
  } catch (error) {
    console.error("Gemini API Error:", error);
    res.status(500).json({
      reply: "Maaf kijiye, server ya Gemini API mein thodi dikkat aa rahi hai.",
      action: "NONE",
      target: "",
      requiresAuth: false
    });
  }
});

const PORT = process.env.PORT || 3000;
app.listen(PORT, '0.0.0.0', () => {
  console.log(`SARA AI Backend running on http://0.0.0.0:${PORT}`);
});
