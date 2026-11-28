# A web API on FastAPI; its data is in SQLite (database.py).
# Press ▶, then open the 🌐 window and try /docs.
import uvicorn
from fastapi import FastAPI, HTTPException
from pydantic import BaseModel
from sqlalchemy import select

from database import Session, Todo, init_db

init_db()
app = FastAPI(title="Todos")


class TodoIn(BaseModel):
  title: str


def as_dict(todo: Todo) -> dict:
  return {"id": todo.id, "title": todo.title, "done": todo.done}


@app.get("/")
def home():
  return {"hello": "This API runs on your phone", "docs": "/docs"}


@app.get("/todos")
def list_todos():
  with Session() as db:
    return [as_dict(t) for t in db.scalars(select(Todo))]


@app.post("/todos")
def add_todo(todo: TodoIn):
  with Session() as db:
    item = Todo(title=todo.title)
    db.add(item)
    db.commit()
    return as_dict(item)


@app.post("/todos/{todo_id}/done")
def mark_done(todo_id: int):
  with Session() as db:
    item = db.get(Todo, todo_id)
    if item is None:
      raise HTTPException(404, "No such todo")
    item.done = True
    db.commit()
    return as_dict(item)


uvicorn.run(app, host="127.0.0.1", port=8000)
