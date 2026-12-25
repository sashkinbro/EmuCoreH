/*
    Created on: Nov 6, 2019

	Copyright 2019 flyinghead

	This file is part of Flycast.

    Flycast is free software: you can redistribute it and/or modify
    it under the terms of the GNU General Public License as published by
    the Free Software Foundation, either version 2 of the License, or
    (at your option) any later version.

    Flycast is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU General Public License for more details.

    You should have received a copy of the GNU General Public License
    along with Flycast.  If not, see <https://www.gnu.org/licenses/>.
*/
#include "compiler.h"
#include "vulkan_context.h"

#include <glslang/Public/ResourceLimits.h>
#include <glslang/Public/ShaderLang.h>
#include <glslang/SPIRV/GlslangToSpv.h>
#include <xxhash.h>
#include "oslib/oslib.h"

#include <cstdio>
#include <cstring>
#include <map>
#include <mutex>
#include <unistd.h>

namespace
{
// "ECHS" and a version, to be raised with every change of glslang or of its options.
constexpr u32 CacheMagic[2] { 0x53484345, 1 };
constexpr size_t MaxCacheWords = 2 * 1024 * 1024;	// far more than all the shaders there are

struct CacheHeader
{
	u32 magic[2];
	u64 checksum;	// of all that follows
};

std::mutex cacheMutex;
std::map<u64, std::vector<u32>> cache;	// by the hash of the stage and the text
bool cacheLoaded;
bool cacheChanged;

std::string cachePath() {
	return hostfs::getShaderCachePath("vulkan_shaders.cache");
}

// The entries: hash (2 words), number of words, words
bool parseCache(const std::vector<u32>& words)
{
	for (size_t i = 0; i < words.size(); )
	{
		if (words.size() - i < 3 || words[i + 2] == 0 || words[i + 2] > words.size() - i - 3)
			return false;
		const u32 *code = &words[i + 3];
		cache[words[i] | ((u64)words[i + 1] << 32)] = std::vector<u32>(code, code + words[i + 2]);
		i += 3 + words[i + 2];
	}
	return true;
}

void loadCache()
{
	if (cacheLoaded)
		return;
	cacheLoaded = true;
	const std::string path = cachePath();
	FILE *f = fopen(path.c_str(), "rb");
	if (f == nullptr)
		return;
	fseek(f, 0, SEEK_END);
	const long size = ftell(f) - (long)sizeof(CacheHeader);
	fseek(f, 0, SEEK_SET);
	CacheHeader header;
	std::vector<u32> words;
	bool valid = size > 0 && size % 4 == 0 && (size_t)size <= MaxCacheWords * 4
			&& fread(&header, sizeof(header), 1, f) == 1
			&& memcmp(header.magic, CacheMagic, sizeof(CacheMagic)) == 0;
	if (valid)
	{
		words.resize(size / 4);
		valid = fread(words.data(), 4, words.size(), f) == words.size()
				&& XXH3_64bits(words.data(), size) == header.checksum
				&& parseCache(words);
	}
	fclose(f);
	if (!valid)
	{
		WARN_LOG(RENDERER, "Ignoring invalid shader cache %s", path.c_str());
		cache.clear();
		remove(path.c_str());
	}
}
}

int ShaderCompiler::initCount;

void ShaderCompiler::Init()
{
	if (initCount++ == 0) {
		bool rc = glslang::InitializeProcess();
		verify(rc);
	}
}
void ShaderCompiler::Term()
{
	if (--initCount == 0)
		glslang::FinalizeProcess();
	initCount = std::max(initCount, 0);
}

static EShLanguage translateShaderStage(vk::ShaderStageFlagBits stage)
{
	switch (stage)
	{
	case vk::ShaderStageFlagBits::eVertex:                  return EShLangVertex;
	case vk::ShaderStageFlagBits::eTessellationControl:     return EShLangTessControl;
	case vk::ShaderStageFlagBits::eTessellationEvaluation:  return EShLangTessEvaluation;
	case vk::ShaderStageFlagBits::eGeometry:                return EShLangGeometry;
	case vk::ShaderStageFlagBits::eFragment:                return EShLangFragment;
	case vk::ShaderStageFlagBits::eCompute:                 return EShLangCompute;
	case vk::ShaderStageFlagBits::eRaygenNV:                return EShLangRayGenNV;
	case vk::ShaderStageFlagBits::eAnyHitNV:                return EShLangAnyHitNV;
	case vk::ShaderStageFlagBits::eClosestHitNV:            return EShLangClosestHitNV;
	case vk::ShaderStageFlagBits::eMissNV:                  return EShLangMissNV;
	case vk::ShaderStageFlagBits::eIntersectionNV:          return EShLangIntersectNV;
	case vk::ShaderStageFlagBits::eCallableNV:              return EShLangCallableNV;
	case vk::ShaderStageFlagBits::eTaskNV:                  return EShLangTaskNV;
	case vk::ShaderStageFlagBits::eMeshNV:                  return EShLangMeshNV;

	default:
		die("Unknown shader stage");
		return EShLangVertex;
	}
}

static bool GLSLtoSPV(const vk::ShaderStageFlagBits shaderType, std::string const& glslShader, std::vector<unsigned int> &spvShader)
{
	EShLanguage stage = translateShaderStage(shaderType);

	const char *shaderStrings[1];
	shaderStrings[0] = glslShader.data();

	glslang::TShader shader(stage);
	shader.setStrings(shaderStrings, 1);

	// Enable SPIR-V and Vulkan rules when parsing GLSL
	EShMessages messages = static_cast<EShMessages>(EShMsgSpvRules | EShMsgVulkanRules);

	if (!shader.parse(GetDefaultResources(), 100, false, messages))
	{
		ERROR_LOG(RENDERER, "%s", shader.getInfoLog());
		ERROR_LOG(RENDERER, "%s", shader.getInfoDebugLog());
        return false;  // something didn't work
	}

	glslang::TProgram program;
	program.addShader(&shader);

	//
	// Program-level processing...
	//

	if (!program.link(messages))
	{
		ERROR_LOG(RENDERER, "%s", shader.getInfoLog());
		ERROR_LOG(RENDERER, "%s", shader.getInfoDebugLog());
		return false;
	}

	glslang::GlslangToSpv(*program.getIntermediate(stage), spvShader);
	return true;
}

vk::UniqueShaderModule ShaderCompiler::Compile(vk::ShaderStageFlagBits shaderStage, std::string const& shaderText)
{
	const u64 key = XXH3_64bits_withSeed(shaderText.data(), shaderText.size(), (u64)shaderStage);
	std::vector<unsigned int> shaderSPV;
	{
		std::lock_guard<std::mutex> _(cacheMutex);
		loadCache();
		auto it = cache.find(key);
		if (it != cache.end())
			shaderSPV = it->second;
	}
	if (shaderSPV.empty())
	{
		bool ok = GLSLtoSPV(shaderStage, shaderText, shaderSPV);
		verify(ok);
		std::lock_guard<std::mutex> _(cacheMutex);
		cache[key] = shaderSPV;
		cacheChanged = true;
	}

	return VulkanContext::Instance()->GetDevice().createShaderModuleUnique
			(vk::ShaderModuleCreateInfo(vk::ShaderModuleCreateFlags(), shaderSPV));
}

void ShaderCompiler::SaveCache()
{
	std::lock_guard<std::mutex> _(cacheMutex);
	if (!cacheChanged)
		return;
	std::vector<u32> words;
	for (const auto& [key, code] : cache)
	{
		words.push_back((u32)key);
		words.push_back((u32)(key >> 32));
		words.push_back((u32)code.size());
		words.insert(words.end(), code.begin(), code.end());
	}
	if (words.size() > MaxCacheWords)
		return;
	CacheHeader header { { CacheMagic[0], CacheMagic[1] }, XXH3_64bits(words.data(), words.size() * 4) };

	// Through a temporary file, so that a killed process leaves the old one.
	const std::string path = cachePath();
	const std::string tempPath = path + ".tmp";
	FILE *f = fopen(tempPath.c_str(), "wb");
	if (f == nullptr)
		return;
	bool written = fwrite(&header, sizeof(header), 1, f) == 1
			&& fwrite(words.data(), 4, words.size(), f) == words.size()
			&& fflush(f) == 0 && fsync(fileno(f)) == 0;
	written = fclose(f) == 0 && written;
	if (written && rename(tempPath.c_str(), path.c_str()) == 0)
		cacheChanged = false;
	else
	{
		WARN_LOG(RENDERER, "Unable to store the shader cache %s", path.c_str());
		remove(tempPath.c_str());
	}
}
