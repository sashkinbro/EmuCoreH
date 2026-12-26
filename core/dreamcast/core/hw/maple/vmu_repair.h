#pragma once
#include <algorithm>
#include <cstdint>
#include <cstring>
#include <vector>

// Repairs the file system of a memory card whose last writes never reached the disk.
//
// A game writes a new save in the order data, directory, allocation table, 128 bytes at a time. When the app was killed
// before the last part of the table was written, the directory names a file whose chain of blocks ends in a free block.
// Games then report a failed load at every start and never offer to make a new file.
//
// A file whose blocks lie in a row, as games allocate them, is put together again if the checksum in its header proves it.
// Any other file with a broken chain cannot be read by anything: its entry is removed, so that the game can save again.
namespace vmu
{

struct RepairResult
{
	int rebuilt = 0;
	int removed = 0;

	bool changed() const { return rebuilt + removed != 0; }
};

namespace detail
{

constexpr int BlockSize = 512;
constexpr int TableBlock = 254;
constexpr int DirBlock = 253;
constexpr int DirBlocks = 13;
constexpr int FileBlocks = 241;		// blocks below the directory
constexpr uint16_t Free = 0xfffc;
constexpr uint16_t Last = 0xfffa;

inline uint16_t get16(const uint8_t *p) {
	return (uint16_t)(p[0] | (p[1] << 8));
}
inline void put16(uint8_t *p, uint16_t v) {
	p[0] = (uint8_t)v;
	p[1] = (uint8_t)(v >> 8);
}

// Checks the header of a data file
inline bool checksumMatches(std::vector<uint8_t> file)
{
	if (file.size() < 0x80)
		return false;
	static constexpr uint32_t eyecatchSizes[] { 0, 8064, 4544, 2048 };
	const uint32_t icons = get16(&file[0x40]);
	const uint32_t eyecatch = get16(&file[0x44]);
	const uint16_t expected = get16(&file[0x46]);
	const uint64_t dataSize = get16(&file[0x48]) | ((uint32_t)get16(&file[0x4a]) << 16);
	if (icons == 0 || icons > 3 || eyecatch > 3)
		return false;
	const uint64_t size = 0x80 + icons * 512 + eyecatchSizes[eyecatch] + dataSize;
	if (size > file.size())
		return false;
	file[0x46] = file[0x47] = 0;
	uint32_t crc = 0;
	for (size_t i = 0; i < size; i++)
	{
		crc ^= (uint32_t)file[i] << 8;
		for (int bit = 0; bit < 8; bit++)
			crc = (crc & 0x8000) != 0 ? (crc << 1) ^ 0x1021 : crc << 1;
	}
	return (uint16_t)crc == expected;
}

}

inline RepairResult repair(uint8_t (&card)[128 * 1024])
{
	using namespace detail;
	RepairResult result;
	const uint8_t *root = &card[255 * BlockSize];
	if (std::any_of(root, root + 16, [](uint8_t b) { return b != 0x55; })
			|| get16(root + 0x46) != TableBlock || get16(root + 0x48) != 1
			|| get16(root + 0x4a) != DirBlock || get16(root + 0x4c) != DirBlocks)
		// not formatted, or not in the usual way
		return result;

	uint8_t *table = &card[TableBlock * BlockSize];
	bool owned[FileBlocks] {};
	std::vector<uint8_t *> broken;
	for (int i = 0; i < DirBlocks * 16; i++)
	{
		uint8_t *entry = &card[(DirBlock - i / 16) * BlockSize + (i % 16) * 32];
		if (entry[0] == 0)
			continue;
		std::vector<int> chain;
		bool seen[FileBlocks] {};
		uint16_t block = get16(entry + 2);
		while (block < FileBlocks && !seen[block] && get16(table + block * 2) != Free)
		{
			seen[block] = true;
			chain.push_back(block);
			block = get16(table + block * 2);
		}
		if (block == Last)
			for (int b : chain)
				owned[b] = true;
		else
			broken.push_back(entry);
	}

	for (uint8_t *entry : broken)
	{
		const int first = get16(entry + 2);
		const int size = get16(entry + 24);
		const int last = first - size + 1;
		bool good = entry[0] == 0x33 && size > 0 && first < FileBlocks && last >= 0;
		std::vector<uint8_t> file;
		for (int b = first; good && b >= last; b--)
		{
			const uint16_t next = get16(table + b * 2);
			good = !owned[b] && (next == Free || next == (b == last ? Last : b - 1));
			file.insert(file.end(), &card[b * BlockSize], &card[b * BlockSize] + BlockSize);
		}
		if (good && checksumMatches(std::move(file)))
		{
			for (int b = first; b >= last; b--)
			{
				put16(table + b * 2, b == last ? Last : (uint16_t)(b - 1));
				owned[b] = true;
			}
			result.rebuilt++;
		}
		else
		{
			memset(entry, 0, 32);
			result.removed++;
		}
	}
	if (result.removed != 0)
		// Blocks that no file leads to any more
		for (int b = 0; b < std::min<int>(get16(root + 0x50), FileBlocks); b++)
			if (!owned[b])
				put16(table + b * 2, Free);

	return result;
}

}
