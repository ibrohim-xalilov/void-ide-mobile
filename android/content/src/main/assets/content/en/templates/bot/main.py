# A Telegram bot that says back what it gets.
# 1. In Telegram, ask @BotFather for a new bot and copy its token.
# 2. Put the token in .env: BOT_TOKEN=123456:ABC...
# 3. Press ▶, then write to your bot.
import asyncio
import os

from aiogram import Bot, Dispatcher
from aiogram.filters import CommandStart
from aiogram.types import Message

dp = Dispatcher()


@dp.message(CommandStart())
async def start(message: Message):
  await message.answer("Hello! Send me any text and I will say it back.")


@dp.message()
async def echo(message: Message):
  if message.text:
    await message.answer(message.text)


async def main():
  token = os.getenv("BOT_TOKEN")
  if not token:
    print("Put your bot's token in .env first: BOT_TOKEN=...")
    return
  bot = Bot(token)
  print("The bot is running. Write to it in Telegram.")
  await dp.start_polling(bot)


asyncio.run(main())
