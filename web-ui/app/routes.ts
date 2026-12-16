import { type RouteConfig, index, route } from "@react-router/dev/routes";

const routes = [
  index("routes/home.tsx"),
  route("c/:id", "routes/c.$id.tsx"),
] satisfies RouteConfig;

export default routes;
