// clang++ -std=c++17 -I core/dreamcast/core/hw/maple app/src/test/cpp/vmu_repair_test.cpp
// With the path of a card image as argument it repairs a copy of it: <image>.repaired
#include "vmu_repair.h"
#include <cstdio>
#include <cstdlib>
#include <string>

using namespace vmu::detail;
static uint8_t card[128 * 1024], copy[128 * 1024];

#define CHECK(x) do { if (!(x)) { std::printf("line %d: %s\n", __LINE__, #x); std::exit(1); } } while (0)

static void format()
{
	memset(card, 0, sizeof(card));
	uint8_t *root = &card[255 * BlockSize];
	memset(root, 0x55, 16);
	put16(root + 0x46, 254); put16(root + 0x48, 1); put16(root + 0x4a, 253); put16(root + 0x4c, 13); put16(root + 0x50, 200);
	uint8_t *table = &card[254 * BlockSize];
	for (int b = 0; b < 241; b++) put16(table + b * 2, Free);
	put16(table + 241 * 2, Last);
	for (int b = 242; b < 254; b++) put16(table + b * 2, b - 1);
	put16(table + 254 * 2, Last); put16(table + 255 * 2, Last);
}
static uint8_t *entry(int i) { return &card[253 * BlockSize + i * 32]; }
static uint8_t *link(int b) { return &card[254 * BlockSize + b * 2]; }

static void add(int index, int first, int size, uint8_t seed)
{
	std::vector<uint8_t> data(size * BlockSize);
	for (size_t i = 0; i < data.size(); i++) data[i] = (uint8_t)(i * 7 + seed);
	const uint32_t length = size * BlockSize - 0x80 - 512 - 40;
	put16(&data[0x40], 1); put16(&data[0x44], 0); put16(&data[0x46], 0); put16(&data[0x48], length); put16(&data[0x4a], 0);
	uint32_t crc = 0;
	for (size_t i = 0; i < 0x80 + 512 + length; i++) {
		crc ^= (uint32_t)data[i] << 8;
		for (int k = 0; k < 8; k++) crc = crc & 0x8000 ? (crc << 1) ^ 0x1021 : crc << 1;
	}
	put16(&data[0x46], (uint16_t)crc);
	for (int i = 0; i < size; i++) {
		memcpy(&card[(first - i) * BlockSize], &data[i * BlockSize], BlockSize);
		put16(link(first - i), i == size - 1 ? Last : first - i - 1);
	}
	uint8_t *e = entry(index);
	e[0] = 0x33; put16(e + 2, first); memcpy(e + 4, "TESTFILE", 8); put16(e + 24, size);
}
// The part of the table that a killed app did not write: entries 192 to 255
static void loseLastPart()
{
	for (int b = 192; b < 241; b++) put16(link(b), Free);
}

int main(int argc, char **argv)
{
	if (argc > 1)
	{
		FILE *f = std::fopen(argv[1], "rb");
		CHECK(f != nullptr && std::fread(card, sizeof(card), 1, f) == 1);
		std::fclose(f);
		const auto r = vmu::repair(card);
		std::printf("%s: rebuilt %d removed %d\n", argv[1], r.rebuilt, r.removed);
		f = std::fopen((std::string(argv[1]) + ".repaired").c_str(), "wb");
		CHECK(f != nullptr && std::fwrite(card, sizeof(card), 1, f) == 1);
		std::fclose(f);
		return 0;
	}
	// Nothing is touched on an empty, a sound and an unformatted card
	CHECK(!vmu::repair(card).changed());
	format();
	memcpy(copy, card, sizeof(card)); CHECK(!vmu::repair(card).changed() && !memcmp(copy, card, sizeof(card)));
	add(0, 199, 23, 1); add(1, 176, 7, 2);
	memcpy(copy, card, sizeof(card)); CHECK(!vmu::repair(card).changed() && !memcmp(copy, card, sizeof(card)));
	// The first save of a new card, long and short
	loseLastPart();
	auto r = vmu::repair(card); CHECK(r.rebuilt == 1 && r.removed == 0 && !memcmp(copy, card, sizeof(card)));
	format(); add(0, 199, 5, 3); memcpy(copy, card, sizeof(card)); loseLastPart();
	r = vmu::repair(card); CHECK(r.rebuilt == 1 && r.removed == 0 && !memcmp(copy, card, sizeof(card)));
	// Data that does not agree with the checksum: only that file goes, its blocks are free again
	format(); add(1, 176, 7, 2); memcpy(copy, card, sizeof(card)); add(0, 199, 23, 1); loseLastPart(); card[180 * BlockSize + 9] ^= 1;
	r = vmu::repair(card); CHECK(r.rebuilt == 0 && r.removed == 1 && entry(0)[0] == 0 && !memcmp(&copy[241 * BlockSize], &card[241 * BlockSize], 15 * BlockSize));
	CHECK(!vmu::repair(card).changed());
	// A second game has written over the start of the lost file: the newer one is kept
	format(); add(0, 199, 23, 1); loseLastPart(); add(1, 198, 7, 5); loseLastPart();
	r = vmu::repair(card); CHECK(r.rebuilt == 1 && r.removed == 1 && entry(0)[0] == 0 && entry(1)[0] == 0x33 && get16(link(192)) == Last);
	CHECK(!vmu::repair(card).changed());
	// A chain in a circle, a block outside of the files, a size larger than the card
	format(); add(0, 199, 5, 1); put16(link(196), 199); r = vmu::repair(card); CHECK(r.removed == 1 && !vmu::repair(card).changed());
	format(); add(0, 199, 5, 1); put16(entry(0) + 2, 250); r = vmu::repair(card); CHECK(r.removed == 1 && !vmu::repair(card).changed());
	format(); add(0, 199, 5, 1); loseLastPart(); put16(entry(0) + 24, 5000); r = vmu::repair(card); CHECK(r.removed == 1);
	// Random bytes in the directory and the table
	uint32_t seed = 1;
	auto random = [&] { seed ^= seed << 13; seed ^= seed >> 17; seed ^= seed << 5; return seed; };
	for (int n = 0; n < 20000; n++)
	{
		format(); add(0, 199, 23, 1); add(1, 176, 7, 2);
		for (int k = random() % 40; k >= 0; k--) card[(241 + random() % 14) * BlockSize + random() % 512] = (uint8_t)random();
		vmu::repair(card);
		CHECK(!vmu::repair(card).changed());
	}
	std::printf("Memory card repair tests passed\n");
}
