/*
	Memory for the containers that live only while one block is translated.

	The passes over a block fill maps and sets of a few entries each. With the system's allocator, a
	scene change, thousands of blocks in one frame, spends its time there. Here an allocation is an
	addition, nothing is given back one by one, and the next block starts from the beginning again.

	Only for the thread that translates.
*/
#pragma once
#include <cstddef>
#include <cstdint>
#include <new>

class CompileArena
{
public:
	static void *allocate(size_t size, size_t align)
	{
		const size_t start = (used + align - 1) & ~(align - 1);
		if (align > alignof(std::max_align_t) || start + size > sizeof(memory))
			return ::operator new(size);
		used = start + size;
		return &memory[start];
	}

	static void release(void *p)
	{
		const uintptr_t offset = (uintptr_t)p - (uintptr_t)memory;
		if (offset >= sizeof(memory))
			::operator delete(p);
	}

	// Nothing allocated before may still be in use.
	static void reset() {
		used = 0;
	}

private:
	alignas(std::max_align_t) static inline uint8_t memory[1024 * 1024];
	static inline size_t used = 0;
};

template<typename T>
struct CompileAllocator
{
	using value_type = T;

	CompileAllocator() = default;
	template<typename U>
	CompileAllocator(const CompileAllocator<U>&) {}

	T *allocate(size_t n) {
		return static_cast<T *>(CompileArena::allocate(n * sizeof(T), alignof(T)));
	}
	void deallocate(T *p, size_t) {
		CompileArena::release(p);
	}

	template<typename U>
	bool operator==(const CompileAllocator<U>&) const { return true; }
	template<typename U>
	bool operator!=(const CompileAllocator<U>&) const { return false; }
};
