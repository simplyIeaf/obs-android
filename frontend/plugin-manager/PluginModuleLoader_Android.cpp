#include "PluginModuleLoader.hpp"
#include "PluginManager.hpp"

namespace OBS {
PluginManager::State PluginManager::loadPlugins(bool)
{
	return State::Success;
}

PluginManager::State PluginManager::loadLegacyPlugins(bool)
{
	return State::Success;
}
}
