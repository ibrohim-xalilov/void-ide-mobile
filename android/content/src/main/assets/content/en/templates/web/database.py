# The database: one SQLite file next to main.py. Its address is in .env.
import os

from sqlalchemy import String, create_engine
from sqlalchemy.orm import DeclarativeBase, Mapped, mapped_column, sessionmaker

engine = create_engine(
  os.getenv("DATABASE_URL", "sqlite:///todo.db"),
  connect_args={"check_same_thread": False},
)
Session = sessionmaker(engine)


class Base(DeclarativeBase):
  pass


class Todo(Base):
  __tablename__ = "todos"
  id: Mapped[int] = mapped_column(primary_key=True)
  title: Mapped[str] = mapped_column(String(200))
  done: Mapped[bool] = mapped_column(default=False)


def init_db():
  Base.metadata.create_all(engine)
