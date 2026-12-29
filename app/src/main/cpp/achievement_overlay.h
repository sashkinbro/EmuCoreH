// SPDX-FileCopyrightText: 2026 SBRO
// SPDX-License-Identifier: LicenseRef-EmuCoreH-Proprietary
//
// What rc_client shows during play (challenge and progress indicators, leaderboard trackers), kept as it stands
// now rather than as a queue of changes: a tracker changes every frame and only its newest text is worth handing
// on. The caller locks around it.

#pragma once

#include <cstddef>
#include <cstdint>
#include <string>
#include <vector>

namespace ra_overlay
{

enum Kind : int
{
  CHALLENGE = 0,
  PROGRESS = 1,
  TRACKER = 2,
  KIND_COUNT = 3
};

struct Item
{
  int kind = CHALLENGE;
  uint32_t id = 0;
  bool active = false;
  bool changed = false;
  std::string title;
  std::string text;
  std::string badge;
};

class Table
{
public:
  static constexpr size_t MAX_ITEMS = 32;

  Table() { m_items.reserve(MAX_ITEMS); }

  // The progress indicator is one slot, whichever achievement it shows.
  void Show(int kind, uint32_t id, const char* title, const char* text, const char* badge)
  {
    if (kind == PROGRESS)
      id = 0;
    Item* item = Find(kind, id);
    if (item == nullptr)
    {
      if (m_items.size() >= MAX_ITEMS)
        return;
      m_items.emplace_back();
      item = &m_items.back();
      item->kind = kind;
      item->id = id;
    }
    bool differs = !item->active;
    item->active = true;
    differs |= Assign(item->title, title);
    differs |= Assign(item->text, text);
    differs |= Assign(item->badge, badge);
    item->changed |= differs;
  }

  void Hide(int kind, uint32_t id)
  {
    Item* item = Find(kind, kind == PROGRESS ? 0 : id);
    if (item == nullptr || !item->active)
      return;
    item->active = false;
    item->changed = true;
  }

  // A reset, another game or nobody signed in: whatever was on screen is gone.
  void Clear()
  {
    m_items.clear();
    m_cleared = true;
  }

  // The kind is wanted again, so what is active is told anew.
  void Resend(int kind)
  {
    for (Item& item : m_items)
    {
      if (item.kind == kind && item.active)
        item.changed = true;
    }
  }

  bool TakeCleared()
  {
    const bool cleared = m_cleared;
    m_cleared = false;
    return cleared;
  }

  // Hands the changed items of the wanted kinds to [emit]. Items of other kinds wait, hidden ones are dropped.
  template<typename F>
  void Take(const bool (&wanted)[KIND_COUNT], F&& emit)
  {
    for (size_t i = 0; i < m_items.size();)
    {
      Item& item = m_items[i];
      if (item.changed && wanted[item.kind])
      {
        emit(static_cast<const Item&>(item));
        item.changed = false;
      }
      if (!item.active)
        m_items.erase(m_items.begin() + static_cast<std::ptrdiff_t>(i));
      else
        ++i;
    }
  }

  size_t size() const { return m_items.size(); }

private:
  Item* Find(int kind, uint32_t id)
  {
    for (Item& item : m_items)
    {
      if (item.kind == kind && item.id == id)
        return &item;
    }
    return nullptr;
  }

  static bool Assign(std::string& target, const char* value)
  {
    if (value == nullptr)
      value = "";
    if (target == value)
      return false;
    target = value;
    return true;
  }

  std::vector<Item> m_items;
  bool m_cleared = false;
};

}  // namespace ra_overlay
